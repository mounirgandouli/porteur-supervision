# Depuis la racine du dépôt. Crée .env, ou COMPLÈTE un .env existant avec les variables manquantes.
# Ne modifie ni n'écrase jamais une valeur existante et n'affiche aucun secret (seulement les noms ajoutés).
# Les secrets nouveaux sont en Base64 « URL-safe » (lettres, chiffres, - et _) : sans danger dans une URL JDBC ou un JSON.
$destination = Join-Path (Get-Location) '.env'
$existantes = @{}
$contenu = ''
if (Test-Path -LiteralPath $destination) {
    $contenu = [IO.File]::ReadAllText($destination)
    foreach ($ligne in ($contenu -split "`r?`n")) {
        if ($ligne -match '^\s*([A-Z][A-Z0-9_]*)\s*=') { $existantes[$Matches[1]] = $true }
    }
}
$generateur = [Security.Cryptography.RandomNumberGenerator]::Create()
function Nouveau-Secret([bool]$urlSure) {
    $octets = New-Object byte[] 32
    $generateur.GetBytes($octets)
    $base64 = [Convert]::ToBase64String($octets)
    if ($urlSure) { return $base64.TrimEnd('=').Replace('+', '-').Replace('/', '_') }
    return $base64
}
# Base64 standard : MQTT_CLE_CHIFFREMENT doit être du Base64 de 32 octets (le décodeur de parc-service l'exige).
$standard = @('MQTT_PARC_MOT_DE_PASSE', 'MQTT_TELEMETRIE_MOT_DE_PASSE', 'MQTT_COMMANDES_MOT_DE_PASSE',
    'MQTT_SIMULATEUR_MOT_DE_PASSE', 'MQTT_CLE_CHIFFREMENT')
$urlSures = @('SIMULATEUR_CLIENT_SECRET', 'GESTION_UTILISATEURS_CLIENT_SECRET', 'INCIDENTS_CLIENT_SECRET', 'CAMPAGNES_CLIENT_SECRET', 'POSTGRES_PASSWORD',
    'KEYCLOAK_ADMIN_PASSWORD', 'GRAFANA_ADMIN_PASSWORD')
$lignes = New-Object System.Collections.Generic.List[string]
$ajoutees = New-Object System.Collections.Generic.List[string]
foreach ($nom in $standard) {
    if (-not $existantes.ContainsKey($nom)) { $lignes.Add($nom + '=' + (Nouveau-Secret $false)); $ajoutees.Add($nom) }
}
foreach ($nom in $urlSures) {
    if (-not $existantes.ContainsKey($nom)) { $lignes.Add($nom + '=' + (Nouveau-Secret $true)); $ajoutees.Add($nom) }
}
if (-not $existantes.ContainsKey('KEYCLOAK_ADMIN')) { $lignes.Add('KEYCLOAK_ADMIN=admin'); $ajoutees.Add('KEYCLOAK_ADMIN') }
$generateur.Dispose()
if ($lignes.Count -eq 0) { Write-Output '.env est déjà complet ; aucune modification.'; return }
$prefixe = ''
if ($contenu.Length -gt 0 -and -not $contenu.EndsWith("`n")) { $prefixe = "`n" }
[IO.File]::AppendAllText($destination, $prefixe + (($lignes -join "`n") + "`n"))
Write-Output ('.env ' + $(if ($contenu.Length -eq 0) { 'créé' } else { 'complété' }) + ' ; variables ajoutées (valeurs masquées) : ' + ($ajoutees -join ', '))
Write-Output 'Conserver une sauvegarde privée de MQTT_CLE_CHIFFREMENT (avec la base parc). Sur une installation EXISTANTE,'
Write-Output 'appliquer ensuite les nouveaux secrets à PostgreSQL et Keycloak : ./infra/appliquer-secrets.ps1 (docs/securite.md).'
