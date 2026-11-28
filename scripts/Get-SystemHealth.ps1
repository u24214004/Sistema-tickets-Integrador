[CmdletBinding()]
param(
    # Carpeta de logs de la app (por ejemplo C:\despliegue\tickets\logs).
    [string]$LogDir
)
# $PSScriptRoot is still empty while Windows PowerShell 5.1 evaluates param() defaults.
if (-not $LogDir) { $LogDir = Join-Path (Split-Path $PSScriptRoot -Parent) 'backend\logs' }
# Semáforo rápido de la salud del equipo donde corre la app (taller S31, parte 6).
function Get-Status([double]$Value, [double]$Warning, [double]$Critical) {
    if ($Value -ge $Critical) { return 'CRITICO' }
    elseif ($Value -ge $Warning) { return 'ADVERTENCIA' }
    else { return 'OK' }
}

$cpu = (Get-CimInstance Win32_Processor | Measure-Object -Property LoadPercentage -Average).Average
$cpu = [math]::Round($cpu, 1)
$os = Get-CimInstance Win32_OperatingSystem
$ram = [math]::Round(100 - ($os.FreePhysicalMemory / $os.TotalVisibleMemorySize * 100), 1)
$drive = Get-PSDrive C
$disk = [math]::Round($drive.Used / ($drive.Used + $drive.Free) * 100, 1)

Write-Host '===== SALUD DEL SISTEMA OPERATIVO ====='
Write-Host ('CPU usada   : {0} % -> {1}' -f $cpu, (Get-Status $cpu 70 85))
Write-Host ('RAM usada   : {0} % -> {1}' -f $ram, (Get-Status $ram 80 90))
Write-Host ('Disco C:    : {0} % -> {1}' -f $disk, (Get-Status $disk 80 90))

$java = Get-Process java -ErrorAction SilentlyContinue | Sort-Object WorkingSet64 -Descending | Select-Object -First 1
if ($java) {
    Write-Host ('Proceso java: PID {0}, {1} MB de RAM' -f $java.Id, [math]::Round($java.WorkingSet64 / 1MB))
} else {
    Write-Host 'Proceso java: NO ENCONTRADO -> CRITICO'
}

if (Test-Path -LiteralPath $LogDir) {
    $size = (Get-ChildItem -LiteralPath $LogDir -File | Measure-Object -Property Length -Sum).Sum
    Write-Host ('Logs        : {0} MB en {1} (límite de rotación: 50 MB)' -f [math]::Round($size / 1MB, 1), $LogDir)
}

# String keys: an [ordered] dictionary treats an integer index as a position, not a key.
$ports = [ordered]@{ '8080' = 'App de tickets'; '55432' = 'PostgreSQL'; '9090' = 'Prometheus'; '3000' = 'Grafana' }
foreach ($port in $ports.Keys) {
    $open = Test-NetConnection -ComputerName localhost -Port ([int]$port) -InformationLevel Quiet -WarningAction SilentlyContinue
    $text = if ($open) { 'ESCUCHANDO' } else { 'SIN RESPUESTA' }
    Write-Host ('Puerto {0,-5}: {1} ({2})' -f $port, $text, $ports[$port])
}
