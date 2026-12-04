# =============================================================================
#  RESPIRA BELLEZA · Instalador para Windows (lo ejecuta INSTALAR.bat)
# -----------------------------------------------------------------------------
#  1. Busca un JDK 21+ (si no hay, instala Temurin 21 con winget)
#  2. Busca PostgreSQL (si no hay, instala PostgreSQL 18 con winget)
#  3. Crea la base "AHOMcuenta" y el usuario "respira_app" con clave aleatoria
#  4. Genera config\application.properties (claves propias de esta instalación)
#  5. Compila con Maven Wrapper y crea el acceso directo del Escritorio
#  Volver a ejecutarlo = ACTUALIZAR (no toca la base de datos ni la configuración).
# =============================================================================
$ErrorActionPreference = 'Continue'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
New-Item -ItemType Directory -Force -Path 'config', 'logs', 'uploads' | Out-Null

function Step($n, $text) { Write-Host "`n[$n/5] $text" -ForegroundColor Cyan }
function Fail($text) {
    Write-Host "`n  ERROR: $text" -ForegroundColor Red
    Write-Host '  Revisa el mensaje, corrige y vuelve a ejecutar INSTALAR.bat' -ForegroundColor Yellow
    exit 1
}
function New-Secret([int]$bytes) {
    $b = New-Object byte[] $bytes
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
    ($b | ForEach-Object { $_.ToString('x2') }) -join ''
}
function Write-Utf8($path, $text) {
    [IO.File]::WriteAllText((Join-Path $root $path), $text, (New-Object Text.UTF8Encoding($false)))
}

# ---------------------------------------------------------------- 1. Java ----
function Find-Jdk {
    # Se buscan JDK reales (carpeta con bin\java.exe y bin\javac.exe); los atajos
    # "javapath" de Oracle se ignoran porque no sirven como JAVA_HOME para Maven.
    $c = @()
    $c += Get-ChildItem "$env:ProgramFiles\Java\jdk-*\bin\java.exe",
                        "$env:ProgramFiles\Eclipse Adoptium\*\bin\java.exe",
                        "$env:ProgramFiles\Microsoft\jdk*\bin\java.exe",
                        "$env:USERPROFILE\.jdks\*\bin\java.exe" -ErrorAction SilentlyContinue |
          Sort-Object { $_.Directory.Parent.Name } -Descending | ForEach-Object FullName
    if ($env:JAVA_HOME) { $c += Join-Path $env:JAVA_HOME 'bin\java.exe' }
    $cmd = Get-Command java -ErrorAction SilentlyContinue
    if ($cmd) { $c += $cmd.Source }
    foreach ($j in ($c | Select-Object -Unique)) {
        if (-not (Test-Path $j) -or $j -like '*\javapath\*') { continue }
        if (-not (Test-Path (Join-Path (Split-Path $j) 'javac.exe'))) { continue }   # debe ser JDK
        $v = cmd /c "`"$j`" -version 2>&1" | Out-String
        if ($v -match 'version "(\d+)' -and [int]$Matches[1] -ge 21) { return $j }
    }
    return $null
}

Step 1 'Buscando Java (JDK 21 o superior)...'
$java = Find-Jdk
if (-not $java) {
    Write-Host '  No se encontro un JDK 21+. Instalando Eclipse Temurin 21 (gratuito)...'
    winget install -e --id EclipseAdoptium.Temurin.21.JDK --accept-source-agreements --accept-package-agreements
    $java = Find-Jdk
    if (-not $java) { Fail 'No se pudo instalar Java. Instala un JDK 21+ desde https://adoptium.net y repite.' }
}
$env:JAVA_HOME = Split-Path (Split-Path $java)
Write-Utf8 'config\java.txt' $java
Write-Host "  Java: $java"

# ----------------------------------------------------------- 2. PostgreSQL ----
function Find-Psql {
    Get-ChildItem "$env:ProgramFiles\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
        Sort-Object { [int]($_.Directory.Parent.Name -replace '\D', '') } -Descending |
        Select-Object -First 1 -ExpandProperty FullName
}

Step 2 'Base de datos PostgreSQL...'
$cfg = 'config\application.properties'
if (Test-Path $cfg) {
    Write-Host '  Ya configurada (se conserva la base de datos y sus datos).'
} else {
    $psql = Find-Psql
    if (-not $psql) {
        Write-Host '  Instalando PostgreSQL 18 (Windows pedira permiso de administrador)...'
        $super = New-Secret 12
        winget install -e --id PostgreSQL.PostgreSQL.18 --accept-source-agreements --accept-package-agreements `
            --override "--mode unattended --unattendedmodeui minimal --superpassword $super --serverport 5432"
        $psql = Find-Psql
        if (-not $psql) { Fail 'No se pudo instalar PostgreSQL. Instalalo desde https://www.postgresql.org/download/windows/ y repite.' }
        Write-Utf8 'config\postgres-admin.txt' ("Usuario administrador de PostgreSQL: postgres`r`nContrasena: $super`r`n" +
            "Guardala en un lugar seguro. Solo se necesita para administrar la base (pgAdmin, respaldos).`r`n")
        Write-Host '  La clave del administrador de PostgreSQL se guardo en config\postgres-admin.txt' -ForegroundColor Yellow
        Start-Sleep -Seconds 5
    } else {
        Write-Host "  PostgreSQL encontrado: $psql"
        $sec = Read-Host '  Escribe la contrasena del usuario "postgres" (la que elegiste al instalar PostgreSQL)' -AsSecureString
        $super = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
    }

    $env:PGPASSWORD = $super
    $ok = & $psql -U postgres -h localhost -tAc 'SELECT 1' 2>&1
    if ("$ok".Trim() -ne '1') { Remove-Item Env:PGPASSWORD; Fail "No se pudo conectar a PostgreSQL: $ok" }

    $app = New-Secret 16
    & $psql -U postgres -h localhost -v ON_ERROR_STOP=1 -q -c ("DO `$`$BEGIN IF EXISTS (SELECT FROM pg_roles WHERE rolname='respira_app') " +
        "THEN ALTER ROLE respira_app LOGIN PASSWORD '$app'; ELSE CREATE ROLE respira_app LOGIN PASSWORD '$app'; END IF; END`$`$;")
    if ($LASTEXITCODE -ne 0) { Remove-Item Env:PGPASSWORD; Fail 'No se pudo crear el usuario de la base de datos.' }

    # La base se llama "AHOMcuenta" (con mayusculas): el SQL va en un archivo
    # temporal para que PowerShell no altere las comillas dobles.
    $exists = & $psql -U postgres -h localhost -tAc "SELECT 1 FROM pg_database WHERE datname='AHOMcuenta'"
    if ("$exists".Trim() -ne '1') {
        $tmp = Join-Path $env:TEMP 'ahom_crear_bd.sql'
        [IO.File]::WriteAllText($tmp, 'CREATE DATABASE "AHOMcuenta" OWNER respira_app ENCODING ''UTF8'' TEMPLATE template0;', (New-Object Text.UTF8Encoding($false)))
        & $psql -U postgres -h localhost -v ON_ERROR_STOP=1 -q -f $tmp
        $code = $LASTEXITCODE
        Remove-Item $tmp -ErrorAction SilentlyContinue
        if ($code -ne 0) { Remove-Item Env:PGPASSWORD; Fail 'No se pudo crear la base de datos AHOMcuenta.' }
    }
    & $psql -U postgres -h localhost -d AHOMcuenta -q -c 'CREATE EXTENSION IF NOT EXISTS btree_gist'
    Remove-Item Env:PGPASSWORD

    $jwt = New-Secret 32
    Write-Utf8 $cfg @"
# =====================================================================
#  Configuracion PROPIA de esta instalacion (generada por INSTALAR.bat)
#  NO la compartas ni la subas a internet: contiene claves.
# =====================================================================
spring.datasource.url=jdbc:postgresql://localhost:5432/AHOMcuenta
spring.datasource.username=respira_app
spring.datasource.password=$app
app.jwt-secret=$jwt
app.url=http://localhost:8080
# true = carga usuarios y datos de demostracion la primera vez
app.demo-data=true
# Correo para recuperar contrasenas (opcional), ejemplo Gmail:
#spring.mail.host=smtp.gmail.com
#spring.mail.port=587
#spring.mail.username=tucorreo@gmail.com
#spring.mail.password=xxxx xxxx xxxx xxxx
"@
    Write-Host '  Base "AHOMcuenta" lista. Configuracion guardada en config\application.properties'
}

# ------------------------------------------------------------ 3. Compilar ----
Step 3 'Compilando el sistema (la primera vez descarga librerias: 2-5 min)...'
cmd /c "mvnw.cmd -B -DskipTests clean package > logs\build.log 2>&1"
if ($LASTEXITCODE -ne 0 -or -not (Test-Path 'target\respira-belleza.jar')) {
    Get-Content 'logs\build.log' -Tail 40
    Fail 'La compilacion fallo. El detalle completo esta en logs\build.log'
}
Write-Host '  Compilado: target\respira-belleza.jar'

# ------------------------------------------------------ 4. Acceso directo ----
Step 4 'Creando acceso directo en el Escritorio...'
$w = New-Object -ComObject WScript.Shell
$s = $w.CreateShortcut((Join-Path ([Environment]::GetFolderPath('Desktop')) 'Respira Belleza.lnk'))
$s.TargetPath = Join-Path $root 'INICIAR.bat'
$s.WorkingDirectory = $root
$s.IconLocation = Join-Path $root 'src\main\resources\static\img\favicon.ico'
$s.Save()

# --------------------------------------------------------------- 5. Listo ----
Step 5 'Listo.'
Write-Host ''
Write-Host '  ================================================' -ForegroundColor Green
Write-Host '   Sistema instalado. Se abrira en el navegador.' -ForegroundColor Green
Write-Host '   Usuario: gerente   Contrasena: Respira2026' -ForegroundColor Green
Write-Host '   Otro dia: icono "Respira Belleza" del Escritorio' -ForegroundColor Green
Write-Host '  ================================================' -ForegroundColor Green
exit 0
