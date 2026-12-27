
# Run from the extracted source tree. Requires a full JDK 25 and local Minecraft/Fabric files.
[CmdletBinding(DefaultParameterSetName='Installed')]
param(
    [Parameter(ParameterSetName='Installed',Mandatory=$true)][string]$VersionDirectory,
    [Parameter(ParameterSetName='Installed')][string]$FabricApiJar,
    [Parameter(ParameterSetName='Installed')][string]$LibrariesDirectory,
    [Parameter(ParameterSetName='Installed')][string]$MinecraftJar,
    [Parameter(ParameterSetName='Explicit',Mandatory=$true)][string]$ClassPath,
    [string]$JavaHome=$env:JAVA_HOME
)
$ErrorActionPreference='Stop'
if(!$JavaHome) { throw 'Point JAVA_HOME at JDK 25, or specify -JavaHome.' }
$compiler=Join-Path $JavaHome 'bin/javac.exe'
$java=Join-Path $JavaHome 'bin/java.exe'
$jar=Join-Path $JavaHome 'bin/jar.exe'
foreach($tool in @($compiler,$java,$jar)) {
    if(!(Test-Path -LiteralPath $tool -PathType Leaf)){throw "Missing JDK tool $tool"}
}
$work=Join-Path $PSScriptRoot 'target'
$temp=Join-Path $work ('build-'+[guid]::NewGuid().ToString('N'))
$classes=Join-Path $temp 'classes'
$tests=Join-Path $temp 'tests'
$mods=Join-Path $temp 'modules'
foreach($dir in @($classes,$tests,$mods)){[void][IO.Directory]::CreateDirectory($dir)}
if($PSCmdlet.ParameterSetName -eq 'Installed'){
    $instance=Get-Item -LiteralPath $VersionDirectory
    if(!$instance.PSIsContainer){throw 'VersionDirectory must contain the 26.2 Fabric version JSON.'}
    $manifest=Join-Path $instance.FullName ($instance.Name+'.json')
    $meta=[IO.File]::ReadAllText($manifest) | ConvertFrom-Json
    if(!$LibrariesDirectory){$LibrariesDirectory=Join-Path $instance.Parent.Parent.FullName 'libraries'}
    if(!$MinecraftJar){
        $MinecraftJar=Join-Path $instance.FullName ($instance.Name+'.jar')
        if(!(Test-Path -LiteralPath $MinecraftJar) -and $meta.inheritsFrom){
            $MinecraftJar=Join-Path $instance.Parent.FullName ($meta.inheritsFrom+'/'+$meta.inheritsFrom+'.jar')
        }
    }
    $paths=@((Get-Item -LiteralPath $MinecraftJar).FullName)
    $manifests=@($meta)
    if($meta.inheritsFrom){
        $baseJson=Join-Path $instance.Parent.FullName ($meta.inheritsFrom+'/'+$meta.inheritsFrom+'.json')
        if(Test-Path -LiteralPath $baseJson){$manifests+=([IO.File]::ReadAllText($baseJson)|ConvertFrom-Json)}
    }
    foreach($m in $manifests){
        foreach($lib in $m.libraries){
            $relative=$lib.downloads.artifact.path
            if(!$relative){
                $fields=$lib.name.Split(':')
                if($fields.Length -lt 3){continue}
                $relative=$fields[0].Replace('.','/')+'/'+$fields[1]+'/'+$fields[2]+'/'+$fields[1]+'-'+$fields[2]+'.jar'
            }
            if($relative -match '-natives-'){continue}
            $p=Join-Path $LibrariesDirectory $relative
            if(Test-Path -LiteralPath $p -PathType Leaf){$paths+=(Get-Item -LiteralPath $p).FullName}
        }
    }
    if(!$FabricApiJar){
        $api=@(Get-ChildItem -LiteralPath (Join-Path $instance.FullName 'mods') -Filter 'fabric-api-*.jar' -File)
        if($api.Count -ne 1){throw 'Specify the Fabric API 26.2 bundle with -FabricApiJar.'}
        $FabricApiJar=$api[0].FullName
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $api=[IO.Compression.ZipFile]::OpenRead((Get-Item -LiteralPath $FabricApiJar).FullName)
    try{
        foreach($entry in $api.Entries){
            if($entry.FullName -notmatch '^META-INF/jars/[^/\\]+\.jar$'){continue}
            $dest=Join-Path $mods ([IO.Path]::GetFileName($entry.FullName))
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,$dest)
            $paths+=$dest
        }
    }finally{$api.Dispose()}
    if(!(Get-ChildItem -LiteralPath $mods -Filter 'fabric-networking-api*.jar')){
        throw 'Fabric API networking module was not found in the specified Fabric API bundle.'
    }
    $ClassPath=($paths|Select-Object -Unique) -join ';'
}
$utf=[Text.UTF8Encoding]::new($false)
function Invoke-IslandCompilation {
    param([string]$Folder,[string]$Libraries,[string[]]$Sources)
    $list=Join-Path $Folder '../compile-args.txt'
    $values=@('-encoding','UTF-8','--release','25','-proc:none','-classpath',$Libraries,'-d',$Folder)+$Sources
    $strings=@($values|ForEach-Object {'"'+$_.Replace('\','/')+'"'})
    [IO.File]::WriteAllLines($list,[string[]]$strings,$utf)
    & $compiler '-J-Dfile.encoding=UTF-8' ('@'+$list)
    if($LASTEXITCODE -ne 0){throw 'Compilation failed. Check JDK and Fabric 26.2 libraries.'}
}
$wire=(Get-Item -LiteralPath (Join-Path (Split-Path $PSScriptRoot) 'voice/src/main/java/cn/xianjian/islandvoice/protocol/VoiceWire.java')).FullName
$main=@($wire)+@(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src/main/java') -File -Filter '*.java' -Recurse|Sort-Object FullName|ForEach-Object {$_.FullName})
$testSources=@(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src/test/java') -File -Filter '*.java' -Recurse|ForEach-Object {$_.FullName})
Invoke-IslandCompilation -Folder $classes -Libraries $ClassPath -Sources $main
Invoke-IslandCompilation -Folder $tests -Libraries $classes -Sources $testSources
& $java -cp ($classes+';'+$tests) cn.xianjian.islandvoice.SpeechTest
if($LASTEXITCODE -ne 0){throw 'Offline audio acceptance tests failed.'}
$target=Join-Path $work 'IslandVoice-1.3.0-fabric-26.2.jar'
& $jar --create --date=2026-12-26T00:00:00Z --file $target -C $classes . -C (Join-Path $PSScriptRoot 'src/main/resources') .
if($LASTEXITCODE -ne 0){throw 'Cannot write IslandVoice JAR.'}
Write-Output $target
Get-FileHash -LiteralPath $target -Algorithm SHA256
