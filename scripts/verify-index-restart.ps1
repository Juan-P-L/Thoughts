param(
  [Parameter(Mandatory=$true)][string]$Serial,
  [Parameter(Mandatory=$true)][string]$EvidenceDirectory
)
$ErrorActionPreference='Stop'
$adb=(Get-Command adb.exe).Source
New-Item -ItemType Directory -Force -Path $EvidenceDirectory | Out-Null
function Invoke-Device([string]$Name,[string[]]$Arguments) {
  $stdout=Join-Path $EvidenceDirectory "$Name.stdout.txt"
  $stderr=Join-Path $EvidenceDirectory "$Name.stderr.txt"
  $process=Start-Process -FilePath $adb -ArgumentList (@('-s',$Serial)+$Arguments) -PassThru -WindowStyle Hidden -RedirectStandardOutput $stdout -RedirectStandardError $stderr
  if(-not $process.WaitForExit(90000)) { $process.Kill(); throw "$Name timed out" }
  $output=Get-Content $stdout -Raw
  if($process.ExitCode -ne 0) { throw "$Name failed: $(Get-Content $stderr -Raw)" }
  return $output
}
function Invoke-Phase([string]$Phase,[string]$Class) {
  $arguments=@('shell','am','instrument','-w','-r','-e','class',$Class)
  if($Phase -in @('seed','verify')) { $arguments+=@('-e','recoveryPhase',$Phase) }
  $arguments+='com.thoughts.app.test/androidx.test.runner.AndroidJUnitRunner'
  $output=Invoke-Device $Phase $arguments
  if($output -notmatch 'OK \(1 test\)' -or $output -match 'FAILURES|INSTRUMENTATION_FAILED') { throw "$Phase did not execute exactly one passing test: $output" }
  return $output
}
Invoke-Phase 'settings' 'com.thoughts.app.recovery.RecoverySettingsTest'
Invoke-Phase 'seed' 'com.thoughts.app.recovery.RecoveryRestartTest'
Invoke-Device 'force-stop' @('shell','am','force-stop','com.thoughts.app')
Invoke-Phase 'verify' 'com.thoughts.app.recovery.RecoveryRestartTest'
'RECOVERY_RESTART_PASS'
