param(
 [Parameter(Mandatory=$true)][string]$Serial,
 [Parameter(Mandatory=$true)][string]$EvidenceDirectory,
 [string]$Phase='ask',
 [ValidateSet('historical','same-language-v1','operational')][string]$Suite='historical',
 [string]$CandidateFile='', [string]$CandidateVersion='', [string]$CandidateSize='',
 [string]$CandidateSha='', [string]$CandidateUrl='', [string]$CandidateLicense=''
)
$ErrorActionPreference='Stop'
$adb=(Get-Command adb.exe).Source
New-Item -ItemType Directory -Force $EvidenceDirectory|Out-Null
function Device([string[]]$Arguments) { & $adb -s $Serial @Arguments; if($LASTEXITCODE -ne 0){throw "ADB failed"} }
'Airplane mode owner-confirmed; no radio checks or changes per owner instruction.'|Set-Content (Join-Path $EvidenceDirectory 'offline-owner-confirmed.txt')
try {
 Device @('shell','am','force-stop','com.thoughts.app')
 $a=@('-s',$Serial,'shell','am','instrument','-w','-r','-e','class',$(if($Suite -eq 'operational'){'com.thoughts.app.qualification.ProductionQualificationOperationalTest'}elseif($Suite -eq 'same-language-v1'){'com.thoughts.app.qualification.SameLanguageQualificationDeviceTest'}else{'com.thoughts.app.qualification.GenerationQualificationDeviceTest'}),'-e','thoughtsQualification','1','-e','phase',$Phase)
 if($CandidateFile){$a+=@('-e','candidateFile',$CandidateFile,'-e','candidateVersion',$CandidateVersion,'-e','candidateSize',$CandidateSize,'-e','candidateSha',$CandidateSha,'-e','candidateUrl',$CandidateUrl,'-e','candidateLicense',$CandidateLicense)}
 $a+='com.thoughts.app.test/androidx.test.runner.AndroidJUnitRunner'
 $stdout=Join-Path $EvidenceDirectory 'instrumentation.txt'
 $p=Start-Process $adb -ArgumentList $a -PassThru -WindowStyle Hidden -RedirectStandardOutput $stdout -RedirectStandardError (Join-Path $EvidenceDirectory 'instrumentation.stderr.txt')
 if(-not $p.WaitForExit(600000)){$p.Kill();throw 'Qualification timed out; incomplete, not pass'}
 $output=Get-Content $stdout -Raw
 Device @('shell','run-as','com.thoughts.app','cat',$(if($Suite -eq 'operational'){'files/operational-results.jsonl'}elseif($Suite -eq 'same-language-v1'){'files/same-language-v1-results.jsonl'}else{'files/qualification-results.jsonl'}))|Set-Content (Join-Path $EvidenceDirectory 'results.jsonl')
 Device @('shell','run-as','com.thoughts.app','cat',$(if($Suite -eq 'operational'){'files/operational-boundary.jsonl'}elseif($Suite -eq 'same-language-v1'){'files/same-language-v1-boundary.jsonl'}else{'files/qualification-boundary.jsonl'}))|Set-Content (Join-Path $EvidenceDirectory 'boundary.jsonl')
 if($p.ExitCode -ne 0 -or $output -notmatch 'OK \(1 test\)' -or $output -match 'FAILURES|INSTRUMENTATION_FAILED'){throw "Qualification did not execute successfully: $output"}
 'CAPTURE_COMPLETE_REQUIRES_SEMANTIC_REVIEW'
} finally {
 Device @('shell','am','force-stop','com.thoughts.app')
}