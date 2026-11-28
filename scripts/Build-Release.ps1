[CmdletBinding()]
param(
    [string]$JavaHome = $env:JAVA_HOME,
    # Optional folder that plays the role of the server (for example C:\despliegue\tickets).
    [string]$DeployDir
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$frontend = Join-Path $projectRoot 'frontend'
$backend = Join-Path $projectRoot 'backend'
$static = Join-Path $backend 'src\main\resources\static'

if (-not $JavaHome -or -not (Test-Path -LiteralPath (Join-Path $JavaHome 'bin\java.exe'))) {
    throw 'Indica un JDK 21: -JavaHome C:\ruta\jdk-21'
}

$previousJavaHome = $env:JAVA_HOME
$previousPath = $env:Path
try {
    Write-Host '1/3 Compilando el frontend para producción...'
    Push-Location $frontend
    try {
        & npm.cmd ci
        if ($LASTEXITCODE -ne 0) { throw 'No se pudieron instalar las dependencias del frontend.' }
        & npm.cmd run build
        if ($LASTEXITCODE -ne 0) { throw 'Falló la compilación del frontend.' }
    } finally { Pop-Location }

    Write-Host '2/3 Copiando el frontend compilado a backend\src\main\resources\static...'
    # static/ is generated on every build and ignored by Git, so it is safe to replace it.
    if (Test-Path -LiteralPath $static) { Remove-Item -LiteralPath $static -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $static | Out-Null
    Copy-Item -Path (Join-Path $frontend 'dist\*') -Destination $static -Recurse -Force

    Write-Host '3/3 Empaquetando el JAR con Maven (incluye las pruebas)...'
    $env:JAVA_HOME = $JavaHome
    $env:Path = "$JavaHome\bin;$previousPath"
    Push-Location $backend
    try {
        & .\mvnw.cmd -B clean package
        if ($LASTEXITCODE -ne 0) { throw 'Falló mvn clean package. No despliegues este build.' }
    } finally { Pop-Location }

    $jar = Get-ChildItem -LiteralPath (Join-Path $backend 'target') -Filter 'tickets-*.jar' | Select-Object -First 1
    if (-not $jar) { throw 'No se encontró el JAR generado en backend\target.' }
    Write-Host "JAR generado: $($jar.FullName)"

    if ($DeployDir) {
        New-Item -ItemType Directory -Force -Path $DeployDir | Out-Null
        Get-ChildItem -LiteralPath $DeployDir -Filter 'tickets-*.jar' | Remove-Item -Force
        Copy-Item -LiteralPath $jar.FullName -Destination $DeployDir -Force
        $launcher = Join-Path $DeployDir 'iniciar-tickets.bat'
        if (-not (Test-Path -LiteralPath $launcher)) {
            Copy-Item -LiteralPath (Join-Path $projectRoot 'deploy\iniciar-tickets.example.bat') -Destination $launcher
            Write-Host "Se creó ${launcher}: completa DB_PASSWORD y JWT_SECRET antes de ejecutarlo."
        }
        Write-Host "Despliegue listo en $DeployDir"
    }
} finally {
    $env:JAVA_HOME = $previousJavaHome
    $env:Path = $previousPath
}
