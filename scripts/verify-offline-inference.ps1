param(
  [Parameter(Mandatory=$true)][ValidatePattern('^[a-zA-Z0-9._:-]+$')][string]$Serial,
  [Parameter(Mandatory=$true)][string]$LogsDir,
  [string]$Adb = 'adb',
  [ValidateSet('ipc','ipv4','ipv6','java','java-url','dns','existing-write','send','connect','thread','future-thread','notes-only','success','cancel-summary','cancel-ask','cold-failure')]
  [string[]]$Modes = @('ipc','ipv4','ipv6','java','java-url','dns','existing-write','send','connect','thread','future-thread','notes-only','success','cancel-summary','cancel-ask','cold-failure')
)
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force -Path $LogsDir | Out-Null
function Device([string[]]$DeviceArgs) {
  $value = & $Adb -s $Serial @DeviceArgs 2>&1
  if ($LASTEXITCODE -ne 0) { throw "adb failed: $($DeviceArgs[0])" }
  return ($value -join "`n")
}
function Snapshot {
  return [ordered]@{
    airplane = (Device -DeviceArgs @('shell','settings','get','global','airplane_mode_on')).Trim()
    wifi = (Device -DeviceArgs @('shell','settings','get','global','wifi_on')).Trim()
    data = (Device -DeviceArgs @('shell','settings','get','global','mobile_data')).Trim()
    wifi_status = Device -DeviceArgs @('shell','cmd','wifi','status')
    default_network = ((Device -DeviceArgs @('shell','dumpsys','connectivity')) -split "`n" | Where-Object { $_ -match '^Active default network:' }) -join ''
  }
}
if ((Device -DeviceArgs @('get-state')).Trim() -ne 'device') { throw 'Explicit device must be connected.' }
if ((Device -DeviceArgs @('shell','getprop','ro.product.cpu.abi')).Trim() -ne 'x86_64') { throw 'This bounded native policy is audited only for x86_64.' }
$before = Snapshot
$before | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $LogsDir 'radio-before.json')
$results = @()
try {
  $null = Device -DeviceArgs @('shell','cmd','connectivity','airplane-mode','enable')
  $null = Device -DeviceArgs @('shell','svc','wifi','disable')
  $null = Device -DeviceArgs @('shell','svc','data','disable')
  for ($attempt=0; $attempt -lt 40; $attempt++) {
    $during = Snapshot
    if ($during.airplane -eq '1' -and $during.wifi -eq '0' -and $during.data -eq '0' -and $during.default_network -match 'none|null|-1') { break }
    Start-Sleep -Milliseconds 250
  }
  $during | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $LogsDir 'radio-during.json')
  if ($during.airplane -ne '1' -or $during.wifi -ne '0' -or $during.data -ne '0' -or $during.default_network -notmatch 'none|null|-1') { throw 'Actual offline connectivity was not established; no AI run may be counted.' }
  foreach ($mode in $Modes) {
    $null = Device -DeviceArgs @('shell','am','force-stop','com.thoughts.app')
    $null = Device -DeviceArgs @('logcat','-c')
    $positive = $mode -in @('ipv4','ipv6','java','java-url','dns','existing-write','send','connect','thread','future-thread')
    $real = $mode -in @('success','cancel-summary','cancel-ask','cold-failure')
    $class = if ($mode -eq 'notes-only') { 'com.thoughts.app.offline.NotesOnlyOfflineSuite' } elseif ($real) { 'com.thoughts.app.offline.RealOfflineInferenceDeviceTest' } else { 'com.thoughts.app.offline.NativeGuardFeasibilityTest' }
    $instrumentArgs = @('shell','am','instrument','-w','-r','-e','class',$class,'-e','disableAnalytics','true','-e','guardMode',$mode)
    if ($real) { $instrumentArgs += @('-e','thoughtsRealOffline','1') }
    elseif ($mode -eq 'notes-only') { $instrumentArgs += @('-e','thoughtsNotesOnly','1') }
    else { $instrumentArgs += @('-e','thoughtsNativeGuard','1') }
    $instrumentArgs += 'com.thoughts.app.test/androidx.test.runner.AndroidJUnitRunner'
    $output = Device -DeviceArgs $instrumentArgs
    $output | Set-Content -LiteralPath (Join-Path $LogsDir "$mode-instrumentation.txt")
    $log = Device -DeviceArgs @('logcat','-d','-b','all','-v','threadtime','-s','ThoughtsNativeGuard:I','RealOfflineInference:I','OfflineNotesOnly:I','LiteRtLmEngine:I','MediaPipeTextEmbedder:I','TestRunner:I','auditd:I')
    $log | Set-Content -LiteralPath (Join-Path $LogsDir "$mode-logcat.txt")
    $exitInfo = Device -DeviceArgs @('shell','dumpsys','activity','exit-info','com.thoughts.app')
    $exitInfo | Set-Content -LiteralPath (Join-Path $LogsDir "$mode-exit-info.txt")
    $installed = [regex]::Match($log,'(?m)^\S+\s+\S+\s+(\d+)\s+\d+\s+I\s+(?:ThoughtsNativeGuard|RealOfflineInference): INSTALLED .*tsync=0 errno=0 .*mode='+[regex]::Escape($mode)+'\s*$')
    $signal31 = $installed.Success -and $exitInfo -match ('(?s)pid='+$installed.Groups[1].Value+' [^\n]*\n\s+process=com\.thoughts\.app reason=2 \(SIGNALED\)[^\n]*status=31')
    $normalPass = $output -match 'OK \([1-9]\d* tests?\)' -and $output -match 'INSTRUMENTATION_CODE: -1' -and $output -notmatch 'Process crashed|FAILURES|AssumptionViolated'
    if ($positive) { $passed = $installed.Success -and $signal31 -and $output -match 'Process crashed' -and $log -match ('ATTEMPT mode='+[regex]::Escape($mode)) }
    elseif ($mode -eq 'notes-only') { $passed = $normalPass -and $log -match 'NOTES_ONLY_PASS http_attempts=0 native_calls=0' }
    elseif ($real) { $passed = $normalPass -and $installed.Success -and -not $signal31 -and $log -match ('OPERATION_PASS mode='+[regex]::Escape($mode)+' http_attempts=0') -and $log -match ('FIXTURE_CLEANUP_COMPLETE mode='+[regex]::Escape($mode)) }
    else { $passed = $normalPass -and $installed.Success -and -not $signal31 -and $log -match 'IPC_PASS' }
    $results += [ordered]@{ mode=$mode; passed=$passed; guard_installed=$installed.Success; pid=$installed.Groups[1].Value; signal31=$signal31 }
    $results | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $LogsDir 'results.json')
    $null = Device -DeviceArgs @('shell','am','force-stop','com.thoughts.app')
    if (-not $passed) { throw "Mode $mode did not pass the explicit guard/result checks; inspect raw files." }
  }
} finally {
  $null = Device -DeviceArgs @('shell','am','force-stop','com.thoughts.app')
  $null = Device -DeviceArgs @('shell','cmd','connectivity','airplane-mode',$(if ($before.airplane -eq '1') {'enable'} else {'disable'}))
  $null = Device -DeviceArgs @('shell','svc','wifi',$(if ($before.wifi -eq '1') {'enable'} else {'disable'}))
  $null = Device -DeviceArgs @('shell','svc','data',$(if ($before.data -eq '1') {'enable'} else {'disable'}))
  for ($attempt=0; $attempt -lt 40; $attempt++) {
    $after = Snapshot
    $wifiRestored = if ($before.wifi_status -match 'Wifi is enabled') { $after.wifi_status -match 'Wifi is enabled' } else { $after.wifi_status -match 'Wifi is disabled' }
    $networkRestored = if ($before.default_network -match 'network: \d+') { $after.default_network -match 'network: \d+' } else { $true }
    if ($after.airplane -eq $before.airplane -and $after.wifi -eq $before.wifi -and $after.data -eq $before.data -and $wifiRestored -and $networkRestored) { break }
    Start-Sleep -Milliseconds 250
  }
  $after | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $LogsDir 'radio-after.json')
  if ($after.airplane -ne $before.airplane -or $after.wifi -ne $before.wifi -or $after.data -ne $before.data -or -not $wifiRestored -or -not $networkRestored) { throw 'Radio setting restoration did not match the saved state.' }
}
$results | Format-Table
