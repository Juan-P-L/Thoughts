param([Parameter(Mandatory=$true)][string]$Serial,[Parameter(Mandatory=$true)][string]$EvidenceDirectory,[ValidateSet('integrated','recovery-seed','recovery-verify','manual-seed','manual-cleanup')][string]$Phase='integrated')
$ErrorActionPreference='Stop'
$adb=(Get-Command adb.exe).Source
New-Item -ItemType Directory -Force $EvidenceDirectory|Out-Null
$class=if($Phase -eq 'integrated'){'com.thoughts.app.acceptance.MvpIntegratedAcceptanceTest'}elseif($Phase -like 'manual-*'){'com.thoughts.app.acceptance.MvpManualFixturesTest'}else{'com.thoughts.app.recovery.RecoveryRestartTest'}
$a=@('-s',$Serial,'shell','am','instrument','-w','-r','-e','class',$class)
if($Phase -eq 'integrated'){$a+=@('-e','thoughtsMvpAcceptance','1')}elseif($Phase -like 'manual-*'){$a+=@('-e','mvpManualPhase',$(if($Phase -eq 'manual-seed'){'seed'}else{'cleanup'}))}else{$a+=@('-e','recoveryPhase',$(if($Phase -eq 'recovery-seed'){'seed'}else{'verify'}))}
$a+='com.thoughts.app.test/androidx.test.runner.AndroidJUnitRunner'
$stdout=Join-Path $EvidenceDirectory 'instrumentation.txt'
$p=Start-Process $adb -ArgumentList $a -PassThru -WindowStyle Hidden -RedirectStandardOutput $stdout -RedirectStandardError (Join-Path $EvidenceDirectory 'stderr.txt')
if(-not $p.WaitForExit(600000)){$p.Kill();throw 'Timed out; no pass'}
$output=Get-Content $stdout -Raw
if($Phase -eq 'integrated'){& $adb -s $Serial shell run-as com.thoughts.app cat files/mvp-integrated-results.jsonl|Set-Content (Join-Path $EvidenceDirectory 'results.jsonl')}
if($p.ExitCode -ne 0 -or $output -notmatch 'OK \(1 test\)' -or $output -match 'FAILURES|INSTRUMENTATION_FAILED'){throw "Final acceptance failed:$output"}
'PASS_EXECUTED_1_TEST'