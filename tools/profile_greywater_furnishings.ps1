param(
    [ValidateSet('AB', 'AA')][string]$Comparison = 'AB',
    [ValidateSet('ordinary', 'high-resolution')][string]$Waiter = 'high-resolution',
    [ValidateRange(1, 30)][int]$Pairs = 4,
    [string]$Java = 'C:/Program Files/Java/jdk-17/bin/java.exe',
    [string]$Jar = 'gpu-client/target/BeckenburgGPU.jar',
    [string]$Output = ("build/greywater-furnishing-profile/$(Get-Date -Format 'yyyyMMdd-HHmmss')-$Comparison-$Waiter")
)

$ErrorActionPreference = 'Stop'
$javaPath = (Resolve-Path -LiteralPath $Java).Path
$javac = Join-Path (Split-Path $javaPath) 'javac.exe'
$jarPath = (Resolve-Path -LiteralPath $Jar).Path
$archiveHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $jarPath).Hash
$outRoot = (New-Item -ItemType Directory -Force -Path $Output).FullName
$runsDirectory = Join-Path $outRoot 'runs'
if (Test-Path -LiteralPath $runsDirectory) { throw 'Choose a fresh output directory for a new set of pairs' }
$control = (New-Item -ItemType Directory -Force -Path (Join-Path $outRoot 'control-classes')).FullName
$source = Join-Path $PSScriptRoot 'java/GreywaterFurnishingProfile.java'
$preferences = Join-Path $PSScriptRoot '../src/test/java/org/beckenburg/VerificationPreferencesFactory.java'
& $javac --release 17 -encoding UTF-8 -cp $jarPath -d $control $preferences $source
if ($LASTEXITCODE -ne 0) { throw 'Cannot compile the isolated GPU replay and preferences' }
$classpath = $control + [IO.Path]::PathSeparator + $jarPath
$secondArm = if ($Comparison -eq 'AA') { 'baseline-repeat' } else { 'fitted' }

for ($pair = 1; $pair -le $Pairs; $pair++) {
    $order = if ($pair % 2 -eq 1) { @('baseline', $secondArm) } else { @($secondArm, 'baseline') }
    foreach ($arm in $order) {
        $variant = if ($arm -eq 'fitted') { 'fitted' } else { 'baseline' }
        $run = Join-Path $runsDirectory "pair-$pair/$arm"
        $profileHome = (New-Item -ItemType Directory -Force -Path (Join-Path $run 'isolated-home')).FullName
        $profileTemp = (New-Item -ItemType Directory -Force -Path (Join-Path $run 'isolated-tmp')).FullName
        $log = Join-Path $run 'runtime.log'
        & $javaPath -Xms256m -Xmx1g '-Djava.awt.headless=true' `
            '-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory' `
            "-Duser.home=$profileHome" "-Djava.io.tmpdir=$profileTemp" -cp $classpath org.beckenburg.GreywaterFurnishingProfile `
            $variant $run $Waiter *> $log
        if ($LASTEXITCODE -ne 0) {
            Get-Content -LiteralPath $log -Tail 20
            throw "Greywater replay failed on pair $pair arm $arm"
        }
        Write-Output "Pair $pair $arm"
        Get-Content -LiteralPath $log -Tail 1
    }
}

if ((Get-FileHash -Algorithm SHA256 -LiteralPath $jarPath).Hash -ne $archiveHash) {
    throw 'The shaded archive changed during the replay'
}
$summarizer = Join-Path $PSScriptRoot 'summarize_greywater_furnishings.py'
& python $summarizer $outRoot --jar $jarPath --comparison $Comparison --waiter $Waiter --pairs $Pairs
if ($LASTEXITCODE -ne 0) { throw 'Cannot summarize the matched Greywater replay' }
