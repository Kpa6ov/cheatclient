param(
    [string]$Command = '',
    [string]$CommandFile = '',
    [string]$HostName = '127.0.0.1',
    [int]$Port = 25575,
    [string]$Password = 'labpass'
)

function Send-Packet {
    param($Stream, [int]$Id, [int]$Type, [string]$Body)
    $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes($Body)
    $length = 4 + 4 + $bodyBytes.Length + 2
    $ms = New-Object System.IO.MemoryStream
    $bw = New-Object System.IO.BinaryWriter($ms)
    $bw.Write([int]$length)
    $bw.Write([int]$Id)
    $bw.Write([int]$Type)
    $bw.Write($bodyBytes)
    $bw.Write([byte]0)
    $bw.Write([byte]0)
    $bw.Flush()
    $bytes = $ms.ToArray()
    $Stream.Write($bytes, 0, $bytes.Length)
    $Stream.Flush()
}

function Read-Packet {
    param($Stream)
    $lenBytes = New-Object byte[] 4
    $read = $Stream.Read($lenBytes, 0, 4)
    if ($read -lt 4) { return $null }
    $len = [BitConverter]::ToInt32($lenBytes, 0)
    $payload = New-Object byte[] $len
    $offset = 0
    while ($offset -lt $len) {
        $n = $Stream.Read($payload, $offset, $len - $offset)
        if ($n -le 0) { break }
        $offset += $n
    }
    $id = [BitConverter]::ToInt32($payload, 0)
    $type = [BitConverter]::ToInt32($payload, 4)
    $body = [System.Text.Encoding]::UTF8.GetString($payload, 8, [Math]::Max(0, $len - 10))
    return [pscustomobject]@{ Id = $id; Type = $type; Body = $body }
}

$client = New-Object System.Net.Sockets.TcpClient
$client.Connect($HostName, $Port)
$stream = $client.GetStream()
$stream.ReadTimeout = 5000

Send-Packet -Stream $stream -Id 1 -Type 3 -Body $Password
$auth = Read-Packet -Stream $stream
if (-not $auth -or $auth.Id -eq -1) {
    Write-Output 'AUTH FAILED'
    $client.Close()
    exit 1
}

$commands = @()
if ($CommandFile) { $commands = Get-Content $CommandFile | Where-Object { $_.Trim() -ne '' -and -not $_.StartsWith('#') } }
elseif ($Command) { $commands = @($Command) }
$id = 2
foreach ($cmd in $commands) {
    Send-Packet -Stream $stream -Id $id -Type 2 -Body $cmd
    $response = Read-Packet -Stream $stream
    Write-Output ("[" + $cmd + "] -> " + ($(if ($response) { $response.Body } else { 'NO RESPONSE' })))
    $id++
}
$client.Close()
