param([string]$OutputDirectory = 'dist',[string]$Version='0.2.2')
$ErrorActionPreference='Stop'
$projectRoot=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$destination=[IO.Path]::GetFullPath((Join-Path $projectRoot $OutputDirectory))
if(-not $destination.StartsWith($projectRoot+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { throw 'Output must remain inside the project.' }
New-Item -ItemType Directory -Force -Path $destination | Out-Null
$declaredVersion=[regex]::Match((Get-Content (Join-Path $projectRoot 'app\build.gradle.kts') -Raw),'versionName\s*=\s*"([^"]+)"').Groups[1].Value
if($Version -ne $declaredVersion) { throw "Requested version $Version differs from source version $declaredVersion. Build the current preview first." }
$files=@(git -C $projectRoot ls-files --cached --others --exclude-standard)
if($LASTEXITCODE -ne 0) { throw 'Could not enumerate source files with git.' }
foreach($required in @('app/build.gradle.kts','gradle/wrapper/gradle-wrapper.jar','gradlew','README.md')) {
    if($required -notin $files) { throw "Required source is missing: $required" }
}
$apk=Join-Path $projectRoot 'app\build\outputs\apk\preview\app-preview.apk'
if(-not (Test-Path -LiteralPath $apk)) { throw 'Build :app:assemblePreview first.' }
$apkOut=Join-Path $destination "Folio-$Version-preview.apk"
Copy-Item -LiteralPath $apk -Destination $apkOut -Force
$zipPath=Join-Path $destination "Folio-$Version-source.zip"
if(Test-Path -LiteralPath $zipPath) { Remove-Item -LiteralPath $zipPath }
$archive=[IO.Compression.ZipFile]::Open($zipPath,[IO.Compression.ZipArchiveMode]::Create)
try {
    foreach($relative in $files) {
        # This shared workspace also contains unrelated apps, which are not part of Folio.
        if($relative -notmatch '^(app/|docs/|tools/|\.github/|\.gitignore$|\.gitattributes$|README\.md$|CONTRIBUTING\.md$|SECURITY\.md$|THIRD_PARTY_NOTICES\.md$|build\.gradle\.kts$|settings\.gradle\.kts$|gradle\.properties$|gradle/|gradlew$|gradlew\.bat$)') { continue }
        if($relative.StartsWith('tools/local/')) { continue }
        $file=Join-Path $projectRoot $relative
        if([IO.Path]::GetFullPath($file).StartsWith($destination+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { continue }
        if(Test-Path -LiteralPath $file -PathType Leaf) { [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$file,$relative.Replace('\','/'),[IO.Compression.CompressionLevel]::Optimal) | Out-Null }
    }
} finally { $archive.Dispose() }
$manifest=@{
    version=$Version; status='development preview, debug signed'; date=(Get-Date -Format 'yyyy-MM-dd');
    files=@($apkOut,$zipPath) | ForEach-Object { @{name=[IO.Path]::GetFileName($_);bytes=(Get-Item -LiteralPath $_).Length;sha256=(Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash.ToLowerInvariant()} }
}
$manifest | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $destination 'checksums.json') -Encoding utf8
Get-ChildItem -LiteralPath $destination | Select-Object Name,Length
