# Serves this folder's "site" to the Evade Launcher on this PC only, then opens the launcher against it.
# Anything that isn't in the folder (cosmetics, pictures) comes from evadeclient.com. Nothing is uploaded.
param([switch]$NoLaunch)
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot 'site'))
$base = 'http://localhost:38990'
$live = 'https://evadeclient.com'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
$listener = New-Object Net.HttpListener
$listener.Prefixes.Add("$base/")
$listener.Start()
# Your Evade settings as they were before the first preview start, in case you go back to the released version.
$settings = Join-Path $env:APPDATA '.minecraft\evade\config\evade'
$backup = Join-Path $PSScriptRoot 'settings-backup'
if ((Test-Path $settings) -and -not (Test-Path $backup)) { Copy-Item $settings $backup -Recurse }
if (-not $NoLaunch) {
    $env:JAVA_TOOL_OPTIONS = "-Devade.siteBase=$base"
    Start-Process -FilePath (Join-Path $root 'downloads\Evade-Installer.exe')
}
Write-Host 'Evade preview is running. Keep this window open while you test, then close it.'
while ($listener.IsListening) {
    $ctx = $listener.GetContext()
    $res = $ctx.Response
    try {
        $path = [Uri]::UnescapeDataString($ctx.Request.Url.AbsolutePath).TrimStart('/')
        $file = [IO.Path]::GetFullPath((Join-Path $root $path))
        $inside = $file.StartsWith($root + [IO.Path]::DirectorySeparatorChar)
        if ($ctx.Request.HttpMethod -ne 'GET' -and $ctx.Request.HttpMethod -ne 'HEAD') { $res.StatusCode = 405 }
        elseif ($inside -and [IO.File]::Exists($file)) {
            $in = [IO.File]::OpenRead($file)
            try {
                if ($file.EndsWith('.json')) { $res.ContentType = 'application/json' } else { $res.ContentType = 'application/octet-stream' }
                $res.ContentLength64 = $in.Length
                if ($ctx.Request.HttpMethod -eq 'GET') { $in.CopyTo($res.OutputStream) }
            } finally { $in.Dispose() }
        } else {
            $web = New-Object Net.WebClient
            $web.Headers.Add('User-Agent', 'EvadePreview')
            try {
                $data = $web.DownloadData($live + $ctx.Request.Url.PathAndQuery)
                if ($web.ResponseHeaders['Content-Type']) { $res.ContentType = $web.ResponseHeaders['Content-Type'] }
                $res.ContentLength64 = $data.Length
                if ($ctx.Request.HttpMethod -eq 'GET') { $res.OutputStream.Write($data, 0, $data.Length) }
            } finally { $web.Dispose() }
        }
    } catch {
        try { $res.StatusCode = 404 } catch { }
    } finally {
        try { $res.Close() } catch { }
    }
}
