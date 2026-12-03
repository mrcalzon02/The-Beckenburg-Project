param(
    [string]$Java = 'C:/Program Files/Java/jdk-17/bin/java.exe',
    [string]$Jar = 'gpu-client/target/BeckenburgGPU.jar',
    [string[]]$Sites = @('CASTLE','HOUSE','FARMHOUSE','SCHOOL','MANSION','PRISON','ASYLUM','ACADEMY','COLLEGE','CHURCH','HOLLOW_CREEK'),
    [int]$Runs = 3,
    [int]$Samples = 120,
    [int]$Warmup = 90,
    [int]$Width = 640,
    [string]$Output = 'build/performance-comparison/current',
    [string]$ExtraClasspath = '',
    [string]$SourceLabel = '',
    [switch]$LightsOff,
    [switch]$Freeze,
    [switch]$AllPlayable
)
$ErrorActionPreference='Stop'
if($Runs -lt 1 -or $Samples -lt 1 -or $Warmup -lt 0){throw 'Invalid profile sample count'}
if($AllPlayable -and $PSBoundParameters.ContainsKey('Sites')){throw 'Choose either -AllPlayable or -Sites'}
$javaPath=(Resolve-Path -LiteralPath $Java).Path
$jarPath=(Resolve-Path -LiteralPath $Jar).Path
$outputPath=$ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Output)
New-Item -ItemType Directory -Force -Path $outputPath | Out-Null
$control=Join-Path $outputPath 'control-classes'
New-Item -ItemType Directory -Force -Path $control | Out-Null
$javac=Join-Path (Split-Path $javaPath) 'javac.exe'
& $javac --release 17 -encoding UTF-8 -d $control src/test/java/org/beckenburg/VerificationPreferencesFactory.java
if($LASTEXITCODE -ne 0){throw 'Cannot compile isolated in-memory profile preferences'}
$classpath=$control+[IO.Path]::PathSeparator
if($ExtraClasspath){$classpath+=$ExtraClasspath+[IO.Path]::PathSeparator}
$classpath+=$jarPath
$jvmArgs=@('-Djava.awt.headless=true','-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory')
if($AllPlayable){
    $catalogState=Join-Path $outputPath 'catalog-state'
    New-Item -ItemType Directory -Force -Path $catalogState | Out-Null
    $catalogLog=Join-Path $outputPath 'catalog.log'
    & $javaPath @jvmArgs "-Duser.home=$catalogState" "-Djava.io.tmpdir=$catalogState" -cp $classpath org.beckenburg.CastlePerformanceReview --list-sites *> $catalogLog
    if($LASTEXITCODE -ne 0){Get-Content -LiteralPath $catalogLog -Tail 30;throw 'Cannot read playable sites from the profile classpath'}
    $Sites=@(Get-Content -LiteralPath $catalogLog | ForEach-Object {
        if($_ -cmatch '^PROFILE_SITE ([A-Z][A-Z0-9_]*)$'){$Matches[1]}
    })
    if($Sites.Count -lt 2 -or $Sites[0] -cne 'CASTLE'){throw 'The profile classpath did not report a playable roster with Castle'}
}
$sha=(& git rev-parse HEAD).Trim()
if(-not $SourceLabel){$SourceLabel=$sha}
$overlay=@()
if($ExtraClasspath){
    foreach($entry in $ExtraClasspath.Split([IO.Path]::PathSeparator)){
        if(Test-Path -LiteralPath $entry -PathType Container){
            $overlay+=@(Get-ChildItem -LiteralPath $entry -Recurse -Filter '*.class' | Sort-Object FullName | ForEach-Object {[ordered]@{file=$_.FullName;sha256=(Get-FileHash -Algorithm SHA256 -LiteralPath $_.FullName).Hash}})
        }
    }
}
$metadata=[ordered]@{source_label=$SourceLabel;working_checkout_head=$sha;jar=$jarPath;jar_sha256=(Get-FileHash -Algorithm SHA256 -LiteralPath $jarPath).Hash;overlay_classes=$overlay;sites=$Sites;all_playable=[bool]$AllPlayable;runs=$Runs;samples=$Samples;warmup=$Warmup;width=$Width;lights=(-not $LightsOff);freeze=[bool]$Freeze;timezone=[TimeZoneInfo]::Local.Id;note='Scripted same-instance rendering route; not physical navigation or installed full-round acceptance'}
$metadata | ConvertTo-Json -Depth 5 | Set-Content -Encoding utf8 -LiteralPath (Join-Path $outputPath 'provenance.json')
$results=Join-Path $outputPath 'runs.csv'
'site,run,status,exit_code' | Set-Content -Encoding utf8 -LiteralPath $results
$failures=0
for($run=1;$run -le $Runs;$run++){
    foreach($site in $Sites){
        $destination=Join-Path $outputPath ($site.ToLowerInvariant()+'-'+$run)
        $state=Join-Path $destination 'isolated-state'
        $temporary=Join-Path $state 'tmp'
        New-Item -ItemType Directory -Force -Path $temporary | Out-Null
        $javaArgs=$jvmArgs+@("-Duser.home=$state","-Djava.io.tmpdir=$temporary","-Dbeckenburg.profile.sha=$SourceLabel","-Dbeckenburg.profile.samples=$Samples","-Dbeckenburg.profile.warmup=$Warmup","-Dbeckenburg.profile.width=$Width","-Dbeckenburg.profile.output=$destination","-Dbeckenburg.profile.site=$site",('-Dbeckenburg.profile.lights='+(-not $LightsOff).ToString().ToLowerInvariant()),('-Dbeckenburg.profile.freeze='+$Freeze.ToString().ToLowerInvariant()),'-cp',$classpath,'org.beckenburg.CastlePerformanceReview')
        & $javaPath @javaArgs *> ($destination+'.log')
        $exitCode=$LASTEXITCODE
        if($exitCode -ne 0){
            "$site,$run,failed,$exitCode" | Add-Content -LiteralPath $results
            Get-Content -LiteralPath ($destination+'.log') -Tail 30
            if(-not $AllPlayable){throw "GPU profile failed: $site / $run"}
            $failures++
            continue
        }
        "$site,$run,passed,$exitCode" | Add-Content -LiteralPath $results
        Get-Content -LiteralPath ($destination+'.log') | Select-String '^PROFILE '
    }
}
if($failures){throw "$failures GPU profile runs failed. See $results"}
