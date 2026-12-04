# =============================================================================
#  Respira Belleza - Descarga de fotos reales para la pagina web
#  Fuentes: Pixabay y Pexels (licencias gratuitas, uso comercial permitido).
#  Guarda las fotos en .\fotos-web\img\web\ ; el servidor las sirve en /img/web/...
#  Si falta alguna foto, la web muestra automaticamente la ilustracion .svg.
# =============================================================================
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$proyecto = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$destino  = Join-Path $proyecto 'src\main\resources\static\img\web'
New-Item -ItemType Directory -Force -Path $destino | Out-Null
New-Item -ItemType Directory -Force -Path (Join-Path $proyecto 'logs') | Out-Null
$log = Join-Path $proyecto 'logs\descargar-imagenes.log'
"=== $(Get-Date -Format s)  PowerShell $($PSVersionTable.PSVersion)" | Out-File -FilePath $log -Encoding utf8
function Registrar($texto) { $texto | Out-File -FilePath $log -Encoding utf8 -Append }
$ua = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36'

$fotos = @(
    @{ File = 'hero.jpg'; Url = 'https://cdn.pixabay.com/photo/2017/10/27/16/39/cavitacion-2894851_1280.jpg'; Desc = 'Portada: tratamiento facial con equipo' }
    @{ File = 'area-cirugia.jpg'; Url = 'https://cdn.pixabay.com/photo/2016/11/08/05/29/operation-1807543_1280.jpg'; Desc = 'Cirugia: equipo en sala de operaciones' }
    @{ File = 'area-orl.jpg'; Url = 'https://images.pexels.com/photos/5206951/pexels-photo-5206951.jpeg?auto=compress&cs=tinysrgb&w=1280&fm=jpg'; Desc = 'Otorrinolaringologia: examen con otoscopio' }
    @{ File = 'area-estetica.jpg'; Url = 'https://cdn.pixabay.com/photo/2024/05/10/10/21/woman-8752830_1280.jpg'; Desc = 'Medicina estetica: tratamiento facial' }
    @{ File = 'nosotros.jpg'; Url = 'https://cdn.pixabay.com/photo/2020/11/03/15/31/doctor-5710152_1280.jpg'; Desc = 'Nosotros: consulta medica' }
    @{ File = 'prod-crema.jpg'; Url = 'https://cdn.pixabay.com/photo/2013/10/11/16/46/cream-194116_1280.jpg'; Desc = 'Producto: crema dermocosmetica' }
    @{ File = 'prod-pastilla.jpg'; Url = 'https://cdn.pixabay.com/photo/2023/10/01/14/40/medicine-8287535_1280.jpg'; Desc = 'Producto: medicamentos' }
    @{ File = 'prod-venda.jpg'; Url = 'https://cdn.pixabay.com/photo/2022/11/28/11/58/first-aid-7621899_1280.jpg'; Desc = 'Producto: material de curacion' }
    @{ File = 'prod-spray.jpg'; Url = 'https://cdn.pixabay.com/photo/2020/04/14/18/53/corona-5043864_1280.jpg'; Desc = 'Producto: spray' }
    @{ File = 'prod-gota.jpg'; Url = 'https://cdn.pixabay.com/photo/2020/07/01/04/45/cbd-oil-5358403_1280.jpg'; Desc = 'Producto: gotas / serum' }
)

$ok = 0; $fallos = 0
foreach ($f in $fotos) {
    $archivo = Join-Path $destino $f.File
    if ((Test-Path $archivo) -and ((Get-Item $archivo).Length -gt 20000)) {
        Write-Host ("  ya existe   " + $f.File) -ForegroundColor DarkGray; $ok++; continue
    }
    try {
        $tmp = "$archivo.tmp"
        $referer = if ($f.Url -like '*pexels*') { 'https://www.pexels.com/' } else { 'https://pixabay.com/' }
        $metodo = 'Invoke-WebRequest'
        try {
            Invoke-WebRequest -Uri $f.Url -OutFile $tmp -UseBasicParsing -TimeoutSec 60 -UserAgent $ua -Headers @{ Referer = $referer; Accept = 'image/avif,image/webp,image/*,*/*' }
        } catch {
            Registrar ("  " + $f.File + " Invoke-WebRequest fallo: " + $_.Exception.Message)
            $metodo = 'curl.exe'
            & curl.exe -sSL --fail --max-time 60 -A $ua -e $referer -H 'Accept: image/*,*/*' -o $tmp $f.Url 2>&1 | ForEach-Object { Registrar ("  curl: " + $_) }
            if ($LASTEXITCODE -ne 0) { throw ("curl.exe codigo " + $LASTEXITCODE) }
        }
        $bytes = [System.IO.File]::ReadAllBytes($tmp)
        if ($bytes.Length -lt 20000 -or $bytes[0] -ne 0xFF -or $bytes[1] -ne 0xD8) { throw 'el archivo descargado no es una foto JPG valida' }
        Move-Item -Force $tmp $archivo
        Registrar ("OK " + $f.File + " " + $bytes.Length + " bytes via " + $metodo)
        Write-Host ("  descargada  " + $f.File + "  (" + [math]::Round($bytes.Length/1KB) + " KB)  " + $f.Desc) -ForegroundColor Green
        $ok++
    } catch {
        if (Test-Path "$archivo.tmp") { Remove-Item -Force "$archivo.tmp" }
        Registrar ("ERROR " + $f.File + ": " + $_.Exception.Message)
        Write-Host ("  ERROR       " + $f.File + ": " + $_.Exception.Message) -ForegroundColor Red
        $fallos++
    }
}
Write-Host ""
Write-Host ("Listo: " + $ok + " fotos en " + $destino + $(if ($fallos) { "  ($fallos con error: revisa tu conexion y vuelve a ejecutar)" } else { "" }))
