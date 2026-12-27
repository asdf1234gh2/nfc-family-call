#requires -Version 7.3
param(
    [Parameter(Mandatory)][string]$Serial,
    [string]$ToolsRoot="$env:LOCALAPPDATA\NfcFamilyTools",
    [string]$Adb="$env:USERPROFILE\.local\bin\platform-tools\adb.exe"
)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    $jdk=(Get-ChildItem "$ToolsRoot\jdk\jdk-*" -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName
    $jar="$ToolsRoot\platform\android-36\android.jar"
    $bt="$ToolsRoot\build\android-16"
    $src='.\app\src\main\java\cn\tapfamily\local'
    $base='.\build\font-'+[guid]::NewGuid().ToString('N')
    $classes="$base\classes"
    New-Item -ItemType Directory -Path $classes,"$base\dex" -Force | Out-Null
    & "$jdk\bin\javac.exe" -encoding UTF-8 --release 8 -cp $jar -d $classes "$src\Rules.java" "$src\WxFrame.java" "$src\Avatar.java" "$src\WxPixels.java" '.\tests\android\FontRunner.java'
    & "$jdk\bin\jar.exe" cf "$base\test.jar" -C $classes .
    & "$jdk\bin\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --release --lib $jar --min-api 34 --output "$base\dex" "$base\test.jar"
    & "$bt\aapt2.exe" link -o "$base\raw.apk" -I $jar --manifest '.\tests\android\AndroidManifest.xml'
    & "$jdk\bin\jar.exe" uf "$base\raw.apk" -C "$base\dex" classes.dex
    & "$bt\zipalign.exe" -f 4 "$base\raw.apk" "$base\aligned.apk"
    & "$jdk\bin\java.exe" -jar "$bt\lib\apksigner.jar" sign --ks "$ToolsRoot\keys\family.p12" --ks-pass "file:$ToolsRoot\keys\signing.pass" --v4-signing-enabled false --out "$base\test.apk" "$base\aligned.apk"
    $perms=(& "$bt\aapt2.exe" dump permissions "$base\test.apk" | Out-String).Trim()
    if($perms -ne 'package: cn.tapfamily.fonttest'){throw "Unexpected test package or permissions: $perms"}
    $existing=(& $Adb -s $Serial shell pm list packages cn.tapfamily.fonttest) -contains 'package:cn.tapfamily.fonttest'
    & $Adb -s $Serial install -r -t "$base\test.apk"
    try {
        $report=& $Adb -s $Serial shell am instrument -w cn.tapfamily.fonttest/cn.tapfamily.local.FontRunner
        $report
        if(($report -join ' ') -notmatch 'PASS Android fonts:'){throw 'Android font test failed'}
    } finally {
        # Only the isolated test-only package, and only if installed here.
        if(!$existing){& $Adb -s $Serial uninstall cn.tapfamily.fonttest}
    }
} finally {Pop-Location}
