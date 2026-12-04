# Crea la base AHOMcuenta y el usuario respira_app en el PostgreSQL local,
# y genera config\application.properties para ejecutar desde IntelliJ.
# Uso:  powershell -ExecutionPolicy Bypass -File G:\EsteticaPlus\scripts\crear-base-datos.ps1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$psql = (Get-ChildItem "$env:ProgramFiles\PostgreSQL\*\bin\psql.exe" | Sort-Object FullName -Descending | Select-Object -First 1).FullName
if (-not $psql) { throw 'No se encontro psql.exe de PostgreSQL.' }
Write-Host "PostgreSQL: $psql"

$sec = Read-Host 'Contrasena del usuario "postgres"' -AsSecureString
$env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
$ok = & $psql -U postgres -h localhost -tAc 'SELECT 1'
if ("$ok".Trim() -ne '1') { Remove-Item Env:PGPASSWORD; throw 'No se pudo conectar con esa contrasena.' }

# Clave aleatoria (solo letras y numeros) para el usuario de la aplicacion
$chars = [char[]]'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789'
$app = -join (1..24 | ForEach-Object { $chars | Get-Random })
$jwt = [Convert]::ToBase64String((1..48 | ForEach-Object { [byte](Get-Random -Max 256) }))

& $psql -U postgres -h localhost -v ON_ERROR_STOP=1 -q -c ("DO `$`$BEGIN IF EXISTS (SELECT FROM pg_roles WHERE rolname='respira_app') THEN ALTER ROLE respira_app LOGIN PASSWORD '$app'; ELSE CREATE ROLE respira_app LOGIN PASSWORD '$app'; END IF; END`$`$;")
$exists = & $psql -U postgres -h localhost -tAc "SELECT 1 FROM pg_database WHERE datname='AHOMcuenta'"
if ("$exists".Trim() -ne '1') {
    & $psql -U postgres -h localhost -v ON_ERROR_STOP=1 -q -c 'CREATE DATABASE "AHOMcuenta" OWNER respira_app ENCODING ''UTF8'' TEMPLATE template0'
    Write-Host 'Base AHOMcuenta creada.'
} else {
    & $psql -U postgres -h localhost -q -c 'ALTER DATABASE "AHOMcuenta" OWNER TO respira_app'
    Write-Host 'La base AHOMcuenta ya existia (se conserva).'
}
& $psql -U postgres -h localhost -d AHOMcuenta -v ON_ERROR_STOP=1 -q -c 'CREATE EXTENSION IF NOT EXISTS btree_gist'
& $psql -U postgres -h localhost -d AHOMcuenta -q -c 'ALTER SCHEMA public OWNER TO respira_app'
Remove-Item Env:PGPASSWORD

New-Item -ItemType Directory -Force "$root\config" | Out-Null
@"
spring.datasource.url=jdbc:postgresql://localhost:5432/AHOMcuenta
spring.datasource.username=respira_app
spring.datasource.password=$app
app.jwt-secret=$jwt
app.url=http://localhost:8080
app.demo-data=true
server.port=8080
"@ | Set-Content -Encoding ASCII "$root\config\application.properties"
Write-Host "Listo: $root\config\application.properties" -ForegroundColor Green
