package dev.gomoku.zenyth.data.engine

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.LocalEngineProfile
import dev.gomoku.zenyth.domain.engine.EngineVariant
import dev.gomoku.zenyth.domain.engine.EngineVariantSelector
import dev.gomoku.zenyth.domain.engine.MobileEngineConfig
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The local engine cannot be started, with a reason fit to put on screen. */
class LocalEngineUnavailable(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

/**
 * Puts the on-device engine's working directory in order before it is started.
 *
 * Two locations, and they are not interchangeable:
 *
 *  - **The binary** lives in `nativeLibraryDir` and is never copied. Since
 *    Android 10 an app may not execute a file out of its own data directory;
 *    the one place left is the directory the package manager extracted native
 *    libraries into, and it only extracts entries named `lib*.so`. That is why
 *    the engine ships as `libengine.so` and why the module must set
 *    `jniLibs.useLegacyPackaging = true` — with the modern default the library
 *    is mapped straight out of the APK and no executable path exists at all.
 *  - **Everything the engine reads** (weights, model, `config.toml`) is copied
 *    to `filesDir/engine`, which also becomes its working directory: the build
 *    has no `--config` argument (that lives behind `COMMAND_MODULES`), so Rapfi
 *    finds its config and its weights by resolving them from the cwd.
 *
 * Extraction overwrites rather than wipes. The database used to be `rapfi.db`
 * in this directory; since the library (L5-4) it is the attached entry under
 * `filesDir/library/`, baked into `config.toml`'s `url` by [prepare].
 */
@Singleton
class LocalEngineInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    val engineDir: File get() = File(context.filesDir, ENGINE_DIR)

    fun binaryFor(variant: EngineVariant): File =
        File(context.applicationInfo.nativeLibraryDir, variant.binaryName)

    /**
     * The build to start — dotprod when this CPU has it, plain NEON otherwise.
     * Asked again on every start, so a SIGILL recorded by [markDotprodFailed]
     * takes effect on the very next (re)connect.
     */
    fun variant(): EngineVariant = EngineVariantSelector.choose(
        cpuinfo = runCatching { File(CPUINFO).readText() }.getOrNull(),
        dotprodShipped = binaryFor(EngineVariant.DOTPROD).exists(),
        dotprodFailed = dotprodFailedMarker.exists(),
    )

    /**
     * Remember that the dotprod build died of an illegal instruction here, so
     * every later start uses NEON. Kept in [engineDir], which survives app
     * updates — the CPU does not change with the APK.
     */
    fun markDotprodFailed(exitCode: Int) {
        runCatching {
            engineDir.mkdirs()
            dotprodFailedMarker.writeText("exit $exitCode at ${System.currentTimeMillis()}\n")
        }
    }

    private val dotprodFailedMarker: File get() = File(engineDir, DOTPROD_FAILED_NAME)

    /**
     * Extract on first run (and after every app update), then write the config
     * for [profile]. Returns the working directory to start the engine in.
     *
     * @param databaseUrl the attached library entry's path (L5-4); null keeps
     *   the template's `rapfi.db`.
     *
     * The config is rewritten every time because the profile can change without
     * the APK changing; the 40 MB of weights are only re-extracted when the
     * install itself changed, which is the only thing that can change them.
     */
    fun prepare(profile: LocalEngineProfile, variant: EngineVariant, databaseUrl: String? = null): File =
        install(variant, "") { MobileEngineConfig.render(it, profile, databaseUrl) }

    /**
     * The same for the bots' own engine: a folder inside the engine's that holds
     * nothing but a `config.toml` pointing at the shared weights.
     */
    fun prepareForBots(variant: EngineVariant): File =
        install(variant, BOT_DIR, MobileEngineConfig::renderForBots)

    /** Synchronized: both engines may start at once, and the weights are extracted only once. */
    @Synchronized
    private fun install(variant: EngineVariant, subdir: String, config: (template: String) -> String): File {
        val exe = binaryFor(variant)
        val name = variant.binaryName
        if (!exe.exists()) {
            throw LocalEngineUnavailable(
                tr("온디바이스 엔진 파일이 없습니다 (${exe.path}). ", "The on-device engine file is missing (${exe.path}). ", "本机引擎文件缺失 (${exe.path})。", "端末内エンジンのファイルがありません (${exe.path})。 ") +
                    tr("jniLibs/arm64-v8a/$name 가 빠졌거나 이 기기가 arm64 가 아닙니다.", "Either jniLibs/arm64-v8a/$name was left out, or this device is not arm64.", "可能缺少 jniLibs/arm64-v8a/$name，或本设备不是 arm64。", "jniLibs/arm64-v8a/${name} が抜けているか、この端末が arm64 ではありません。"),
            )
        }
        if (!exe.canExecute()) {
            throw LocalEngineUnavailable(
                tr("엔진 파일에 실행 권한이 없습니다 (${exe.path}). ", "The engine file is not executable (${exe.path}). ", "引擎文件没有执行权限 (${exe.path})。", "エンジンのファイルに実行権限がありません (${exe.path})。 ") +
                    tr("packaging { jniLibs { useLegacyPackaging = true } } 가 빠지면 이렇게 됩니다.", "That is what happens without packaging { jniLibs { useLegacyPackaging = true } }.", "缺少 packaging { jniLibs { useLegacyPackaging = true } } 时会这样。", "packaging { jniLibs { useLegacyPackaging = true } } が抜けるとこうなります。"),
            )
        }

        val dir = engineDir
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw LocalEngineUnavailable(tr("엔진 작업 폴더를 만들 수 없습니다: ${dir.path}", "Could not create the engine's working folder: ${dir.path}", "无法创建引擎工作文件夹: ${dir.path}", "エンジンの作業フォルダを作成できません: ${dir.path}"))
        }

        try {
            val stampFile = File(dir, STAMP_NAME)
            val stamp = installStamp()
            if (runCatching { stampFile.readText() }.getOrNull() != stamp) {
                extractAssets(dir)
                stampFile.writeText(stamp)
            }
            val template = context.assets.open("$ASSET_DIR/$CONFIG_NAME")
                .use { it.readBytes() }
                .decodeToString()
            val home = File(dir, subdir).apply { mkdirs() }
            File(home, CONFIG_NAME).writeText(config(template))
            return home
        } catch (e: LocalEngineUnavailable) {
            throw e
        } catch (e: Exception) {
            throw LocalEngineUnavailable(
                tr("엔진 파일 준비에 실패했습니다: ${e.message ?: e::class.simpleName}", "Could not prepare the engine files: ${e.message ?: e::class.simpleName}", "引擎文件准备失败: ${e.message ?: e::class.simpleName}", "エンジンのファイルを準備できませんでした: ${e.message ?: e::class.simpleName}"),
                e,
            )
        }
    }

    private fun extractAssets(dir: File) {
        val names = context.assets.list(ASSET_DIR).orEmpty()
        if (names.isEmpty()) {
            throw LocalEngineUnavailable(tr("assets/$ASSET_DIR 가 비어 있습니다 — 가중치가 APK 에 들어가지 않았습니다.", "assets/$ASSET_DIR is empty — the weights did not make it into the APK.", "assets/$ASSET_DIR 为空，权重没有打包进 APK。", "assets/${ASSET_DIR} が空です — 重みが APK に入っていません。"))
        }
        for (name in names) {
            // The config is rendered, not copied: it carries the phone's own
            // hash and thread numbers.
            if (name == CONFIG_NAME) continue
            context.assets.open("$ASSET_DIR/$name").use { input ->
                File(dir, name).outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    /**
     * Changes exactly when the installed APK changes, which is the only way the
     * bundled weights can change. Written last, so a copy interrupted halfway
     * (storage full, process killed) is retried on the next start instead of
     * leaving a truncated weight file behind a stamp that says "done".
     */
    private fun installStamp(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
    }.getOrElse { "0" }

    private companion object {
        const val ENGINE_DIR = "engine"
        const val BOT_DIR = "bots"
        const val ASSET_DIR = "engine"
        const val CONFIG_NAME = "config.toml"
        const val STAMP_NAME = ".installed"
        const val DOTPROD_FAILED_NAME = ".dotprod-sigill"
        const val CPUINFO = "/proc/cpuinfo"
    }
}
