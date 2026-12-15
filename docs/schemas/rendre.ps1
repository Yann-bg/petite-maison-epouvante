# Génère les SVG puis les rend en PNG 2x (3840x2160) pour le support de soutenance.
# Usage : powershell -ExecutionPolicy Bypass -File docs\schemas\rendre.ps1
# Prérequis : Python 3, Microsoft Edge (polices Google Fonts : connexion internet requise).
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$racine = Resolve-Path "$PSScriptRoot\..\.."
$images = Join-Path $racine "docs\images"
$edge = "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe"
$profil = Join-Path $env:TEMP "pme-schemas-edge"

python (Join-Path $PSScriptRoot "generer.py")

foreach ($nom in "architecture-technique", "architecture-cible") {
    $svg = Join-Path $images "$nom.svg"
    $png = Join-Path $images "$nom.png"
    $brut = Join-Path $env:TEMP "$nom-brut.png"

    # En headless, la zone affichée est plus petite que la fenêtre : on rend plus haut,
    # puis on recadre exactement au format 16:9. Start-Process : Edge écrit sur stderr.
    Start-Process -FilePath $edge -Wait -WindowStyle Hidden -ArgumentList @(
        "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=2",
        "--window-size=1920,1300", "--virtual-time-budget=8000", "--user-data-dir=`"$profil`"",
        "--screenshot=`"$brut`"", ("file:///" + ($svg -replace '\\', '/')))

    $source = [System.Drawing.Bitmap]::FromFile($brut)
    try {
        $zone = New-Object System.Drawing.Rectangle 0, 0, 3840, 2160
        $recadre = $source.Clone($zone, $source.PixelFormat)
        $recadre.Save($png, [System.Drawing.Imaging.ImageFormat]::Png)
        $recadre.Dispose()
    } finally {
        $source.Dispose()
    }
    Remove-Item $brut
    Write-Host "rendu : $png"
}
