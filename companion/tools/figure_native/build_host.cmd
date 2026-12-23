@echo off
rem PC build and tests (Visual Studio Build Tools):  build_host.cmd <build dir> [ON = with the address sanitizer]
setlocal
set VS=C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools
set CM=%VS%\Common7\IDE\CommonExtensions\Microsoft\CMake
if "%~1"=="" exit /b 2
set ASAN=OFF
if /i "%~2"=="ON" set ASAN=ON
call "%VS%\VC\Auxiliary\Build\vcvars64.bat" >nul || exit /b 1
"%CM%\CMake\bin\cmake.exe" -S "%~dp0." -B "%~1" -G Ninja -DCMAKE_MAKE_PROGRAM="%CM%\Ninja\ninja.exe" -DCMAKE_BUILD_TYPE=Release -DCMAKE_CXX_COMPILER=cl -DFIGURE_ASAN=%ASAN% || exit /b 1
"%CM%\CMake\bin\cmake.exe" --build "%~1" || exit /b 1
"%CM%\CMake\bin\ctest.exe" --test-dir "%~1" --output-on-failure
