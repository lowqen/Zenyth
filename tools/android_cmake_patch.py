#!/usr/bin/env python3
"""[4/7] of tools/build_engine_android.sh: the two Android changes to Rapfi/CMakeLists.txt.

Run inside the Rapfi checkout. tools/check_engine_source.sh runs it too, so the GPL source branch
(lowqen/rapfi android) is compared with exactly what the build compiles.
"""
import pathlib, sys
p = pathlib.Path("Rapfi/CMakeLists.txt")
s = p.read_text(encoding="utf-8")

# B4: 안드로이드는 nativeLibraryDir 로 추출된 lib*.so 만 exec 할 수 있다.
a1 = 'set_target_properties(rapfi PROPERTIES OUTPUT_NAME "pbrain-rapfi")'
if a1 not in s:
    sys.exit("PATCH FAILED: anchor 1 not found - upstream CMakeLists 가 바뀌었습니다")
s = s.replace(a1, a1 + '''

# Android only executes files the package manager extracted into the app's
# nativeLibraryDir, and it only extracts entries named lib*.so. Ship the gomocup
# executable under that name; it is still an ordinary PIE executable.
if(ANDROID)
    set_target_properties(rapfi PROPERTIES
        OUTPUT_NAME "engine" PREFIX "lib" SUFFIX ".so")
endif()''', 1)

# B1: bionic 은 pthread 를 libc 안에 넣어 두어 libpthread 자체가 없다.
a2 = 'elseif(CMAKE_SYSTEM_NAME STREQUAL "Darwin" AND CMAKE_CXX_COMPILER_ID MATCHES "Clang|AppleClang")'
if a2 not in s:
    sys.exit("PATCH FAILED: anchor 2 not found - upstream CMakeLists 가 바뀌었습니다")
s = s.replace(a2, 'elseif(ANDROID)\n'
                  '            # Bionic implements pthread inside libc: there is no libpthread\n'
                  '            # to link against, and asking for one fails the link outright.\n'
                  '            target_link_libraries(rapfi PRIVATE atomic)\n'
                  '        ' + a2, 1)

p.write_text(s, encoding="utf-8")
print("OK: 2 patches applied")
