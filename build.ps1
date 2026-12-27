param(
    [string]$ToolsRoot = "$env:LOCALAPPDATA\NfcFamilyTools",
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$AndroidSdk = $env:ANDROID_HOME
)
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
$root = '.'
$source = Join-Path $root 'app\src\main'
if (!$JavaHome) { $JavaHome = (Get-ChildItem "$ToolsRoot\jdk\jdk-*" -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName }
$jdk = Join-Path $JavaHome 'bin'
if ($AndroidSdk) {
    $jar = Join-Path $AndroidSdk 'platforms\android-36\android.jar'
    $bt = Join-Path $AndroidSdk 'build-tools\36.0.0'
} else {
    $jar = Join-Path $ToolsRoot 'platform\android-36\android.jar'
    $bt = Join-Path $ToolsRoot 'build\android-16'
}
function Invoke-BuildStep {
    param([string]$File, [string[]]$Parameters)
    & $File @Parameters
    if ($LASTEXITCODE -ne 0) { throw "$File failed ($LASTEXITCODE)" }
}
foreach ($file in @("$jdk\javac.exe", $jar, "$bt\lib\d8.jar", "$bt\aapt2.exe")) {
    if (!(Test-Path -LiteralPath $file)) {throw "Missing $file"}
}
$tmp = Join-Path $root ('build\' + [Guid]::NewGuid().ToString('N'))
New-Item -Type Directory -Path "$tmp\classes","$tmp\dex","$tmp\gen","$root\dist" -Force | Out-Null
Invoke-BuildStep "$bt\aapt2.exe" @('compile','--dir',"$source\res",'-o',"$tmp\res.zip")
Invoke-BuildStep "$bt\aapt2.exe" @('link','-o',"$tmp\unsigned.apk",'-I',$jar,'--manifest',"$source\AndroidManifest.xml",'--java',"$tmp\gen",'--auto-add-overlay',"$tmp\res.zip")
$files = @(Get-ChildItem -Path "$source\java","$tmp\gen" -Recurse -Filter '*.java' | ForEach-Object {$_.FullName})
Invoke-BuildStep "$jdk\javac.exe" (@('-encoding','UTF-8','--release','8','-classpath',$jar,'-g:source,lines','-d',"$tmp\classes")+$files)
Invoke-BuildStep "$jdk\jar.exe" @('cf',"$tmp\code.jar",'-C',"$tmp\classes",'.')
Invoke-BuildStep "$jdk\java.exe" @('-cp',"$bt\lib\d8.jar",'com.android.tools.r8.D8','--release','--lib',$jar,'--min-api','29','--output',"$tmp\dex","$tmp\code.jar")
Invoke-BuildStep "$jdk\jar.exe" @('uf',"$tmp\unsigned.apk",'-C',"$tmp\dex",'classes.dex')
Invoke-BuildStep "$bt\zipalign.exe" @('-p','-f','4',"$tmp\unsigned.apk","$tmp\aligned.apk")
$keydir = Join-Path $ToolsRoot 'keys'
$null = [IO.Directory]::CreateDirectory($keydir)
$key = "$keydir\family.p12"
$pass = "$keydir\signing.pass"
if (!(Test-Path -LiteralPath $key)) {
    $bytes = [byte[]]::new(36)
    $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $random.GetBytes($bytes)
    $random.Dispose()
    [IO.File]::WriteAllText($pass,[Convert]::ToBase64String($bytes),[Text.Encoding]::ASCII)
    Invoke-BuildStep "$jdk\keytool.exe" @('-genkeypair','-alias','family','-keystore',$key,'-storetype','PKCS12','-storepass:file',$pass,'-keyalg','RSA','-keysize','3072','-validity','12000','-dname','CN=Family Tap Local')
}
$apk = Join-Path $root 'dist\FamilyTap.apk'
Invoke-BuildStep "$jdk\java.exe" @('-jar',"$bt\lib\apksigner.jar",'sign','--ks',$key,'--ks-pass',"file:$pass",'--v4-signing-enabled','false','--out',$apk,"$tmp\aligned.apk")
Invoke-BuildStep "$jdk\java.exe" @('-jar',"$bt\lib\apksigner.jar",'verify','--verbose',$apk)
Get-FileHash -LiteralPath $apk -Algorithm SHA256 | Format-List
} finally {
    Pop-Location
}
