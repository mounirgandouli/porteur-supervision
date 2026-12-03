# Équivalent PowerShell : exécute infra/qualite/analyser.sh avec Git Bash (voir docs/integration-continue.md).
$racine = Resolve-Path (Join-Path $PSScriptRoot '..\..')
Set-Location $racine
bash infra/qualite/analyser.sh
