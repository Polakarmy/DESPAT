# CFERS - build everything and start a window or a scenario.
#   .\run.ps1        -> P2 resource catalog window (browser, editor, search)
#   .\run.ps1 s3     -> Scenario S3 (Builder + maintenance closure)
#   .\run.ps1 s4     -> Scenario S4 (Flyweight)
param([string]$what = "")
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force out | Out-Null
$files = Get-ChildItem -Recurse -Path cfers -Filter *.java | ForEach-Object { $_.FullName }
javac --release 8 -Xlint:-options -d out $files
if ($LASTEXITCODE -ne 0) { Write-Host "Build failed"; exit 1 }
switch ($what.ToLower()) {
    "s3"    { java -cp out cfers.demo.Scenarios s3 }
    "s4"    { java -cp out cfers.demo.Scenarios s4 }
    default { java -cp out cfers.gui.catalog.CatalogScreens }
}
