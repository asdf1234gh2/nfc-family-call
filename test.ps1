param([string]$ToolsRoot = "$env:LOCALAPPDATA\NfcFamilyTools", [string]$JavaHome=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
if (!$JavaHome) {$JavaHome = (Get-ChildItem "$ToolsRoot\jdk\jdk-*" -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName}
Push-Location -LiteralPath $PSScriptRoot
try {
    New-Item -ItemType Directory -Path '.\build\tests' -Force | Out-Null
    $src = '.\app\src\main\java\cn\tapfamily\local'
    & "$JavaHome\bin\javac.exe" -encoding UTF-8 --release 8 -d .\build\tests "$src\Rules.java" "$src\WxFrame.java" "$src\Avatar.java" .\tests\RulesTest.java .\tests\host\WxPixels.java .\tests\FrameTest.java
    if ($LASTEXITCODE) {throw 'test compilation failed'}
    & "$JavaHome\bin\java.exe" -cp .\build\tests cn.tapfamily.local.RulesTest
    if ($LASTEXITCODE) {throw 'logic tests failed'}
    & "$JavaHome\bin\java.exe" '-Djava.awt.headless=true' -cp .\build\tests cn.tapfamily.local.FrameTest
    if ($LASTEXITCODE) {throw 'window tests failed'}
    if(Test-Path .\dist\FamilyTap.apk){
        & "$JavaHome\bin\java.exe" -jar "$ToolsRoot\build\android-16\lib\apksigner.jar" verify --verbose .\dist\FamilyTap.apk
        if($LASTEXITCODE) {throw 'signature verification failed'}
        $perms = & "$ToolsRoot\build\android-16\aapt2.exe" dump permissions .\dist\FamilyTap.apk
        if($LASTEXITCODE) {throw 'permission check failed'}
        $perms
        if(($perms -join ' ') -match 'android.permission.(INTERNET|READ_CONTACTS|READ_SMS|RECORD_AUDIO|CAMERA|CALL_PHONE|READ_PHONE_STATE|WRITE_SECURE_SETTINGS|SYSTEM_ALERT_WINDOW)') {
            throw 'Unexpected app permission'
        }
    }
} finally {Pop-Location}
