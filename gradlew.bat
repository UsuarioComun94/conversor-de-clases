@echo off
if not defined JAVA_HOME (
    echo Falta JAVA_HOME. Utiliza preparar_y_compilar_windows.ps1
    exit /b 1
)
"%JAVA_HOME%\bin\java.exe" -cp "%~dp0gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
