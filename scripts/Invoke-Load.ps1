[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [int]$Iterations = 300,
    # Cuenta del perfil demo; en otro entorno indica una cuenta de prueba propia.
    [string]$Email = 'cliente@demo.local',
    [string]$Password = 'Demo2026!'
)
# Genera tráfico realista contra la API para ver las señales doradas en Prometheus y Grafana.
# Inicia sesión una sola vez: repetir logins fallidos activaría el bloqueo de intentos.
$ErrorActionPreference = 'Stop'
$api = "$BaseUrl/api"

$body = @{ email = $Email; password = $Password } | ConvertTo-Json
$login = Invoke-RestMethod -Method Post -Uri "$api/auth/login" -ContentType 'application/json' -Body $body
$headers = @{ Authorization = "Bearer $($login.token)" }
Write-Host "Sesión iniciada como $($login.user.email). Generando $Iterations iteraciones..."

$counts = @{ ok = 0; client = 0; server = 0 }
function Send-Request([string]$Path) {
    try {
        Invoke-WebRequest -Uri "$api$Path" -Headers $headers -UseBasicParsing | Out-Null
        $counts.ok++
    } catch {
        $status = [int]$_.Exception.Response.StatusCode
        if ($status -ge 500) { $counts.server++ } else { $counts.client++ }
    }
}

for ($i = 1; $i -le $Iterations; $i++) {
    Send-Request '/tickets?page=0&size=10'
    Send-Request '/tickets/summary'
    # Algunos ids no existen o son de otra empresa: generan 404 como en el uso real.
    Send-Request "/tickets/$(Get-Random -Minimum 1 -Maximum 8)"
    # Filtro inválido cada cierto tiempo: genera 400.
    if ($i % 7 -eq 0) { Send-Request '/tickets?status=CERRADO' }
    # La exportación a Excel es la operación más pesada.
    if ($i % 5 -eq 0) { Send-Request '/reports/tickets.xlsx' }
    if ($i % 25 -eq 0) { Write-Host "Iteración $i de $Iterations" }
}

Write-Host ("Carga terminada: {0} OK, {1} errores 4xx, {2} errores 5xx" -f $counts.ok, $counts.client, $counts.server)
