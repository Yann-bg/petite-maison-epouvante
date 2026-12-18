<#
.SYNOPSIS
    Lance la plateforme complète de La Petite Maison de l'Épouvante sur un PC Windows, de zéro.

.DESCRIPTION
    Rejouable : chaque étape vérifie l'existant avant d'agir.
      1. Droits      : relance le script en administrateur (fichier hosts, tunnel, autorité de confiance)
      2. Outils      : Git (Git Bash), Python, kubectl, Helm, Minikube, Docker Desktop : installés par winget s'ils manquent
      3. Docker      : démarré si besoin ; mémoire de WSL2 vérifiée (Minikube demande 8 Go)
      4. Cluster     : k8s/minikube.sh (Minikube « pme », Argo CD, application racine)
      5. Accès       : minikube tunnel et redirection vers Argo CD, en arrière-plan ; noms dans le fichier hosts
      6. Déploiement : attente des applications Argo CD (une dizaine de minutes au premier lancement)
      7. Confiance   : autorité locale du cluster ajoutée aux autorités racines de la machine
      8. Comptes     : k8s/comptes-demo.sh (alice, bruno, modo)
      9. Bilan       : adresses joignables et identifiants

.PARAMETER Revision
    Branche suivie par Argo CD (main par défaut). Une autre branche doit être poussée sur GitHub.

.PARAMETER Arreter
    Arrête le tunnel, la redirection et Minikube. Le cluster et ses données sont conservés.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\lancer.ps1
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\lancer.ps1 -Arreter
#>
param(
    [string]$Revision = 'main',
    [switch]$Arreter
)

# Continue, et non Stop : sous PowerShell 5.1, une redirection de la sortie d'erreur d'un programme
# externe deviendrait une exception. Le code de retour ($LASTEXITCODE) est vérifié à chaque appel.
$ErrorActionPreference = 'Continue'
$ProgressPreference = 'SilentlyContinue'
[Console]::OutputEncoding = [Text.Encoding]::UTF8

$Profil = 'pme'
$Racine = Split-Path -Parent $PSScriptRoot
$Noms = @('epouvante.local', 'auth.epouvante.local')
$PortArgoCd = 8443
$MemoireMinikubeGo = 8
$MemoireDockerMinGo = 10   # 8 Go pour Minikube, plus la marge de Docker Desktop

function Write-Titre([string]$Texte)   { Write-Host "`n== $Texte" -ForegroundColor Cyan }
function Write-Reussite([string]$Texte)  { Write-Host "   [ok] $Texte" -ForegroundColor Green }
function Write-Detail([string]$Texte)  { Write-Host "   $Texte" }
function Write-Attention([string]$Texte) { Write-Host "   [!] $Texte" -ForegroundColor Yellow }
function Exit-Lancement([string]$Texte) {
    Write-Host "`n[ÉCHEC] $Texte" -ForegroundColor Red
    exit 1
}

# --- 1. Droits ---------------------------------------------------------------------------------------------
$identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host 'Droits administrateur nécessaires (fichier hosts, tunnel, autorité de confiance) : relance du script.'
    $arguments = @('-NoExit', '-ExecutionPolicy', 'Bypass', '-File', "`"$PSCommandPath`"", '-Revision', $Revision)
    if ($Arreter) { $arguments += '-Arreter' }
    Start-Process powershell.exe -Verb RunAs -ArgumentList $arguments
    exit 0
}

# Recharge le PATH depuis le registre : un outil installé par winget devient visible sans rouvrir le terminal
function Import-Chemin {
    $env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
}

function Test-Commande([string]$Nom) { [bool](Get-Command $Nom -ErrorAction SilentlyContinue) }

function Install-Paquet([string]$IdWinget) {
    if (-not (Test-Commande 'winget')) {
        Exit-Lancement "winget est absent : installer « App Installer » depuis le Microsoft Store, puis relancer (paquet manquant : $IdWinget)."
    }
    Write-Detail "installation de $IdWinget..."
    winget install --id $IdWinget -e --source winget --silent --accept-source-agreements --accept-package-agreements | Out-Host
    Import-Chemin
}

function Install-Outil([string]$Commande, [string]$IdWinget) {
    if (-not (Test-Commande $Commande)) {
        Install-Paquet $IdWinget
        if (-not (Test-Commande $Commande)) { Exit-Lancement "$Commande toujours introuvable après installation : fermer ce terminal et relancer." }
    }
    Write-Reussite $Commande
}

# Processus lancés en arrière-plan par ce script (tunnel, redirection vers Argo CD), retrouvés par leur ligne de commande
function Get-ProcessusArrierePlan {
    Get-CimInstance Win32_Process -Filter "Name='minikube.exe' OR Name='kubectl.exe'" |
        Where-Object { $_.CommandLine -match "\stunnel(\s|$)|port-forward\s+svc/argocd-server" }
}
function Clear-ArrierePlan {
    Get-ProcessusArrierePlan | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
}

function Read-SecretCluster([string]$Espace, [string]$Nom, [string]$Cle) { # Get-Secret est un nom de SecretManagement
    $valeur = kubectl -n $Espace get secret $Nom -o "jsonpath={.data.$Cle}" 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $valeur) { return $null }
    [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($valeur))
}

Import-Chemin

if ($Arreter) {
    Write-Titre 'Arrêt'
    Clear-ArrierePlan
    Write-Reussite 'tunnel et redirection arrêtés'
    minikube stop -p $Profil | Out-Host
    Write-Reussite "Minikube arrêté (données conservées : relancer ce script pour reprendre)"
    exit 0
}

# --- 2. Outils ---------------------------------------------------------------------------------------------
Write-Titre '1/8 Outils'
Install-Outil 'git' 'Git.Git'
$Bash = Join-Path $env:ProgramFiles 'Git\bin\bash.exe'   # pas C:\Windows\System32\bash.exe, qui est celui de WSL
if (-not (Test-Path $Bash)) { Exit-Lancement "Git Bash introuvable ($Bash)." }

# python peut n'être qu'un raccourci vers le Microsoft Store : on l'exécute pour en juger
python -c 'import sys' 2>$null
if ($LASTEXITCODE -ne 0) {
    Install-Paquet 'Python.Python.3.13'
    python -c 'import sys' 2>$null
    if ($LASTEXITCODE -ne 0) { Exit-Lancement 'Python toujours introuvable après installation : fermer ce terminal et relancer.' }
}
Write-Reussite 'python'
Install-Outil 'kubectl' 'Kubernetes.kubectl'
Install-Outil 'helm' 'Helm.Helm'
Install-Outil 'minikube' 'Kubernetes.minikube'

if (-not (Test-Commande 'docker')) {
    wsl --status *> $null
    if ($LASTEXITCODE -ne 0) {
        Write-Detail 'installation de WSL2 (moteur de Docker Desktop)...'
        wsl --install --no-distribution | Out-Host
    }
    Install-Paquet 'Docker.DockerDesktop'
    Exit-Lancement "Docker Desktop vient d'être installé : redémarrer le PC, ouvrir Docker Desktop une fois (accepter sa licence), puis relancer ce script."
}
Write-Reussite 'docker'

# --- 3. Docker ---------------------------------------------------------------------------------------------
Write-Titre '2/8 Docker'
function Test-Docker { docker info *> $null; $LASTEXITCODE -eq 0 }
function Wait-Docker {
    for ($i = 0; $i -lt 60 -and -not (Test-Docker); $i++) { Start-Sleep -Seconds 5 }
    if (-not (Test-Docker)) { Exit-Lancement "Docker ne répond pas après 5 minutes : ouvrir Docker Desktop, attendre « Engine running », puis relancer." }
}
if (-not (Test-Docker)) {
    $dockerDesktop = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'
    if (-not (Test-Path $dockerDesktop)) { Exit-Lancement "Docker Desktop introuvable ($dockerDesktop)." }
    Write-Detail 'démarrage de Docker Desktop...'
    Start-Process $dockerDesktop
    Wait-Docker
}
Write-Reussite 'Docker répond'

# Mémoire visible par Docker (WSL2). Docker Desktop n'en reçoit par défaut que la moitié de la RAM.
$memoireDocker = [math]::Round([double](docker info --format '{{.MemTotal}}') / 1GB, 1)
if ($memoireDocker -lt $MemoireDockerMinGo) {
    $ram = [math]::Floor((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1GB)
    $cible = [math]::Min($ram - 4, 12)
    if ($cible -lt $MemoireDockerMinGo) {
        Exit-Lancement "$ram Go de RAM : insuffisant. Minikube demande $MemoireMinikubeGo Go, plus Windows et Docker (16 Go conseillés)."
    }
    Write-Attention "Docker ne dispose que de $memoireDocker Go : WSL2 passe à $cible Go (fichier $env:USERPROFILE\.wslconfig)."
    $wslconfig = Join-Path $env:USERPROFILE '.wslconfig'
    $lignes = @()
    if (Test-Path $wslconfig) { $lignes = @(Get-Content $wslconfig | Where-Object { $_ -notmatch '^\s*memory\s*=' }) }
    if (-not ($lignes -match '^\s*\[wsl2\]')) { $lignes += '[wsl2]' }
    $resultat = foreach ($ligne in $lignes) { $ligne; if ($ligne -match '^\s*\[wsl2\]') { "memory=${cible}GB" } }
    Set-Content -Path $wslconfig -Value $resultat -Encoding ASCII
    Write-Detail 'redémarrage de WSL2 et de Docker Desktop...'
    Get-Process 'Docker Desktop' -ErrorAction SilentlyContinue | Stop-Process -Force
    wsl --shutdown
    Start-Sleep -Seconds 10
    Start-Process (Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe')
    Wait-Docker
    $memoireDocker = [math]::Round([double](docker info --format '{{.MemTotal}}') / 1GB, 1)
}
Write-Reussite "mémoire de Docker : $memoireDocker Go"

# --- 4. Cluster --------------------------------------------------------------------------------------------
Write-Titre "3/8 Cluster Minikube « $Profil » et Argo CD (révision : $Revision)"
# Le tunnel d'un lancement précédent tiendrait les ports 80 et 443
Clear-ArrierePlan
$env:REVISION = $Revision
& $Bash ($Racine.Replace('\', '/') + '/k8s/minikube.sh')
if ($LASTEXITCODE -ne 0) { Exit-Lancement 'k8s/minikube.sh a échoué (voir ci-dessus). Diagnostic : minikube logs -p pme.' }
Write-Reussite 'cluster prêt, Argo CD installé, application racine appliquée'

# --- 5. Accès ----------------------------------------------------------------------------------------------
Write-Titre '4/8 Accès depuis le poste'
# Le tunnel donne l'adresse 127.0.0.1 au service LoadBalancer de Traefik. Il doit tourner pendant le
# déploiement : sans lui, Argo CD attendrait cette adresse et les vagues suivantes resteraient bloquées.
$minikube = (Get-Command minikube).Source
$kubectl = (Get-Command kubectl).Source
Start-Process $minikube -ArgumentList '-p', $Profil, 'tunnel' -WindowStyle Hidden
Write-Reussite 'minikube tunnel en arrière-plan'
Start-Process $kubectl -ArgumentList '-n', 'argocd', 'port-forward', 'svc/argocd-server', "${PortArgoCd}:443" -WindowStyle Hidden
Write-Reussite "Argo CD redirigé sur le port $PortArgoCd"

$hosts = Join-Path $env:SystemRoot 'System32\drivers\etc\hosts'
foreach ($nom in $Noms) {
    if (-not (Select-String -Path $hosts -Pattern "^\s*127\.0\.0\.1\s+$([regex]::Escape($nom))\s*$" -Quiet)) {
        Add-Content -Path $hosts -Value "127.0.0.1 $nom" -Encoding ASCII
        Write-Reussite "$nom ajouté au fichier hosts"
    } else {
        Write-Reussite "$nom déjà dans le fichier hosts"
    }
}

# --- 6. Déploiement ----------------------------------------------------------------------------------------
Write-Titre '5/8 Déploiement par Argo CD (une dizaine de minutes au premier lancement)'
$limite = (Get-Date).AddMinutes(40)
$operateurRelance = $false
do {
    $apps = @((kubectl -n argocd get applications -o json 2>$null | ConvertFrom-Json).items)
    $enAttente = @($apps | Where-Object { $_.status.sync.status -ne 'Synced' -or $_.status.health.status -ne 'Healthy' })
    $pretes = $apps.Count - $enAttente.Count
    Write-Host ("`r   {0:HH:mm:ss}  applications prêtes : {1}/{2}   " -f (Get-Date), $pretes, $apps.Count) -NoNewline
    if ($apps.Count -ge 8 -and $enAttente.Count -eq 0) { break }

    # Au redémarrage du cluster, user-operator de Strimzi peut boucler sur sa sonde de vie (k8s/README.md, Limites)
    if (-not $operateurRelance) {
        $pod = (kubectl -n epouvante get pod -l strimzi.io/name=evenements-entity-operator -o json 2>$null | ConvertFrom-Json).items | Select-Object -First 1
        if ($pod -and ($pod.status.containerStatuses | Where-Object { $_.state.waiting.reason -eq 'CrashLoopBackOff' })) {
            kubectl -n epouvante delete pod $pod.metadata.name --wait=false *> $null
            $operateurRelance = $true
        }
    }
    Start-Sleep -Seconds 15
} while ((Get-Date) -lt $limite)
Write-Host ''
if ($enAttente.Count -gt 0 -or $apps.Count -lt 8) {
    $enAttente | ForEach-Object { Write-Attention "$($_.metadata.name) : $($_.status.sync.status) / $($_.status.health.status)" }
    Exit-Lancement "Déploiement incomplet après 40 minutes. Détail dans Argo CD : https://localhost:$PortArgoCd"
}
Write-Reussite 'toutes les applications Argo CD sont synchronisées et saines'

# --- 7. Confiance ------------------------------------------------------------------------------------------
Write-Titre '6/8 Autorité locale du cluster'
# cert-manager signe les certificats d'epouvante.local avec une autorité créée dans le cluster :
# le navigateur ne les accepte qu'une fois cette autorité installée parmi les racines de confiance.
# Magasin de la machine : pas de fenêtre de confirmation, valable pour tous les comptes du PC.
$pem = Read-SecretCluster -Espace 'cert-manager' -Nom 'epouvante-ac' -Cle 'ca\.crt'
if (-not $pem) { Exit-Lancement "Secret cert-manager/epouvante-ac introuvable." }
$fichierAc = Join-Path $env:TEMP 'epouvante-ac.crt'
Set-Content -Path $fichierAc -Value $pem -Encoding ASCII
$ac = New-Object Security.Cryptography.X509Certificates.X509Certificate2 -ArgumentList $fichierAc
$installees = @(Get-ChildItem Cert:\LocalMachine\Root | Where-Object { $_.Subject -eq $ac.Subject })
# Un cluster recréé a une nouvelle autorité : l'ancienne, devenue inutile, est retirée
$installees | Where-Object { $_.Thumbprint -ne $ac.Thumbprint } | ForEach-Object { Remove-Item -Path "Cert:\LocalMachine\Root\$($_.Thumbprint)" }
if ($installees.Thumbprint -contains $ac.Thumbprint) {
    Write-Reussite 'autorité déjà installée'
} else {
    Import-Certificate -FilePath $fichierAc -CertStoreLocation Cert:\LocalMachine\Root | Out-Null
    Write-Reussite "autorité installée (valable jusqu'au $($ac.NotAfter.ToString('dd/MM/yyyy')))"
    Write-Attention 'fermer toutes les fenêtres du navigateur ouvertes avant ce lancement, pour qu''il la prenne en compte'
}
Remove-Item $fichierAc

# --- 8. Comptes --------------------------------------------------------------------------------------------
Write-Titre '7/8 Comptes de démonstration'
& $Bash ($Racine.Replace('\', '/') + '/k8s/comptes-demo.sh')
if ($LASTEXITCODE -ne 0) { Exit-Lancement 'k8s/comptes-demo.sh a échoué (voir ci-dessus).' }

# --- 9. Bilan ----------------------------------------------------------------------------------------------
Write-Titre '8/8 Vérification des adresses'
foreach ($url in @('https://epouvante.local', 'https://auth.epouvante.local/realms/epouvante')) {
    $code = '000'
    for ($i = 0; $i -lt 12 -and $code -ne '200'; $i++) {
        $code = curl.exe -s -o NUL -w '%{http_code}' --ssl-no-revoke --max-time 10 $url
        if ($code -ne '200') { Start-Sleep -Seconds 5 }
    }
    if ($code -eq '200') { Write-Reussite "$url répond (200)" } else { Write-Attention "$url répond $code" }
}

$motDePasseDemo = Read-SecretCluster -Espace 'epouvante' -Nom 'comptes-demo' -Cle 'password'
$motDePasseArgo = Read-SecretCluster -Espace 'argocd' -Nom 'argocd-initial-admin-secret' -Cle 'password'
Write-Host ''
Write-Host '  La Petite Maison de l''Épouvante est lancée' -ForegroundColor Green
Write-Host ''
Write-Host '  Site            https://epouvante.local'
Write-Host "                  alice / $motDePasseDemo   (membre)"
Write-Host "                  bruno / $motDePasseDemo   (membre)"
Write-Host "                  modo  / $motDePasseDemo   (modérateur)"
Write-Host '  Connexion       https://auth.epouvante.local   (pages de Keycloak ; console d''administration fermée)'
Write-Host "  Argo CD         https://localhost:$PortArgoCd"
Write-Host "                  admin / $motDePasseArgo   (certificat propre à Argo CD : alerte du navigateur attendue)"
Write-Host ''
Write-Host '  Firefox : passer security.enterprise_roots.enabled à true (about:config) pour qu''il accepte l''autorité locale.'
Write-Host '  Arrêt : powershell -ExecutionPolicy Bypass -File scripts\lancer.ps1 -Arreter'
Write-Host '  Le tunnel et la redirection tournent en arrière-plan : ils s''arrêtent avec -Arreter ou au redémarrage du PC.'
