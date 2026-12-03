# Depuis la racine du dépôt, pour une installation EXISTANTE (volumes conservés, jamais de « down -v »).
# POSTGRES_PASSWORD, KEYCLOAK_ADMIN_PASSWORD et les secrets de clients Keycloak de .env ne sont lus qu'à la création
# des volumes : ce script les applique aux bases déjà initialisées, sans rien afficher.
#
#   ./infra/appliquer-secrets.ps1 [-AncienMotDePasseKeycloak <ancien>]
#   docker compose up -d --build        # ensuite, pour que les conteneurs relisent .env
#
# Le paramètre n'est nécessaire que si le mot de passe administrateur actuel de Keycloak n'est pas encore celui de .env.
param([string]$AncienMotDePasseKeycloak = '')
$ErrorActionPreference = 'Stop'

# Lignes NOM=valeur du fichier d'environnement temporaire. Chaque élément est entre parenthèses : en PowerShell la virgule
# lie plus fort que « + », et @('A=' + $x, 'B=' + $y) serait un tableau mal formé (testé dans infra/test_secrets_depot.py).
function New-LignesSecrets($v, $ancien) {
    $admin = if ($v['KEYCLOAK_ADMIN']) { $v['KEYCLOAK_ADMIN'] } else { 'admin' }
    $lignes = @(
        ('KEYCLOAK_ADMIN=' + $admin),
        ('KEYCLOAK_ADMIN_PASSWORD=' + $v['KEYCLOAK_ADMIN_PASSWORD']),
        ('SIMULATEUR_CLIENT_SECRET=' + $v['SIMULATEUR_CLIENT_SECRET']),
        ('GESTION_UTILISATEURS_CLIENT_SECRET=' + $v['GESTION_UTILISATEURS_CLIENT_SECRET']),
        ('POSTGRES_NOUVEAU_MOT_DE_PASSE=' + $v['POSTGRES_PASSWORD']))
    if ($ancien) { $lignes += ('KEYCLOAK_ANCIEN_MOT_DE_PASSE=' + $ancien) }
    return $lignes
}
$env_ = Join-Path (Get-Location) '.env'
if (-not (Test-Path -LiteralPath $env_)) { throw '.env introuvable : exécuter ./infra/mosquitto/generer-secrets.ps1 d''abord.' }
$v = @{}
foreach ($ligne in Get-Content -LiteralPath $env_) {
    if ($ligne -match '^\s*([A-Z][A-Z0-9_]*)\s*=(.*)$') { $v[$Matches[1]] = $Matches[2] }
}
foreach ($nom in 'POSTGRES_PASSWORD', 'KEYCLOAK_ADMIN_PASSWORD', 'SIMULATEUR_CLIENT_SECRET', 'GESTION_UTILISATEURS_CLIENT_SECRET') {
    if (-not $v[$nom]) { throw "Variable manquante dans .env : $nom (lancer generer-secrets.ps1)" }
}
$temporaire = New-TemporaryFile
try {
    # Fichier d'environnement temporaire plutôt que des arguments en ligne de commande ; supprimé à la fin.
    $secrets = New-LignesSecrets $v $AncienMotDePasseKeycloak
    [IO.File]::WriteAllLines($temporaire.FullName, $secrets)

    if (docker ps --format '{{.Names}}' | Select-String -SimpleMatch 'ps-postgres') {
        docker cp infra/postgres/changer-mot-de-passe.sh ps-postgres:/tmp/changer-mot-de-passe.sh | Out-Null
        docker exec --env-file $temporaire.FullName ps-postgres sh /tmp/changer-mot-de-passe.sh
        docker exec ps-postgres rm -f /tmp/changer-mot-de-passe.sh
    } else { Write-Warning 'ps-postgres ne tourne pas : mot de passe PostgreSQL non appliqué.' }

    if (docker ps --format '{{.Names}}' | Select-String -SimpleMatch 'ps-keycloak') {
        docker cp infra/keycloak/mettre-a-jour-secrets.sh ps-keycloak:/tmp/mettre-a-jour-secrets.sh | Out-Null
        docker exec --env-file $temporaire.FullName ps-keycloak bash /tmp/mettre-a-jour-secrets.sh
        docker exec ps-keycloak rm -f /tmp/mettre-a-jour-secrets.sh
    } else { Write-Warning 'ps-keycloak ne tourne pas : secrets Keycloak non appliqués.' }
} finally {
    Remove-Item -LiteralPath $temporaire.FullName -Force -ErrorAction SilentlyContinue
}
Write-Output 'Secrets appliqués. Étape suivante : docker compose up -d --build (les conteneurs relisent .env).'
