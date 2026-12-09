# Run the Java solver with several random seeds on the scored puzzles.
# Each run's programs are validated and merged into out/best_scored.json
# (shortest valid per puzzle), then out/submission.csv is rewritten.
#
# usage:  .\run_seeds.ps1 21 22 23
param([Parameter(ValueFromRemainingArguments = $true)][int[]]$Seeds = @(21))

$root = $PSScriptRoot
Set-Location $root
if (-not (Test-Path java/build/Elf.class)) { javac -d java/build java/Elf.java }
$env:ELF_EVICT = "4"
$env:ELF_EW = "0.1"
foreach ($s in $Seeds) {
    $env:ELF_SEED = "$s"
    Write-Host "seed $s ..."
    java -cp java/build Elf data/scored.txt "out/js_seed$s.txt" 8 1
    python -I src/collect.py scored "out/js_seed$s.txt"
}
