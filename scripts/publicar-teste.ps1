<#
.SYNOPSIS
  Publica leituras aleatorias de dois sensores (temp1 e umid1) no broker MQTT.

.DESCRIPTION
  Servidor, vhost e usuario vem de local.properties (mqtt.defaultHost/Vhost/User) ou das
  variaveis MQTT_HOST, MQTT_VHOST, MQTT_USER. A senha vem de MQTT_SENHA ou e pedida na hora.
  Nada disso e gravado em arquivo.

.EXAMPLE
  .\scripts\publicar-teste.ps1
  .\scripts\publicar-teste.ps1 -Quantidade 30 -IntervaloMs 500
#>
param(
    [int]$Quantidade = 10,
    [int]$IntervaloMs = 0,
    [string]$Topico = 'senai/teste/a'
)

$ErrorActionPreference = 'Stop'

function Get-Prop($name) {
    $file = Join-Path $PSScriptRoot '..\local.properties'
    if (Test-Path $file) {
        $line = Select-String -Path $file -Pattern "^\s*$([regex]::Escape($name))\s*=(.*)$" | Select-Object -First 1
        if ($line) { return $line.Matches[0].Groups[1].Value.Trim() }
    }
}

$server = if ($env:MQTT_HOST) { $env:MQTT_HOST } else { Get-Prop 'mqtt.defaultHost' }
$vhost = if ($env:MQTT_VHOST) { $env:MQTT_VHOST } else { Get-Prop 'mqtt.defaultVhost' }
$user = if ($env:MQTT_USER) { $env:MQTT_USER } else { Get-Prop 'mqtt.defaultUser' }
if (-not ($server -and $vhost -and $user)) { throw 'Defina servidor/vhost/usuario em local.properties ou MQTT_HOST/MQTT_VHOST/MQTT_USER.' }

$password = $env:MQTT_SENHA
if (-not $password) {
    $secure = Read-Host 'Senha do broker' -AsSecureString
    $password = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
}

function Get-Str([string]$text) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($text)
    [byte[]]@([math]::Floor($bytes.Length / 256), ($bytes.Length % 256)) + $bytes
}

function Get-RemainingLength([int]$length) {
    $out = New-Object System.Collections.Generic.List[byte]
    do {
        $digit = $length % 128
        $length = [math]::Floor($length / 128)
        if ($length -gt 0) { $digit = $digit -bor 128 }
        $out.Add([byte]$digit)
    } while ($length -gt 0)
    , $out.ToArray()
}

function Get-Packet([byte]$header, [byte[]]$body) {
    [byte[]]@($header) + (Get-RemainingLength $body.Length) + $body
}

$tcp = New-Object Net.Sockets.TcpClient($server, 8883)
$ssl = New-Object Net.Security.SslStream($tcp.GetStream(), $false)
$ssl.AuthenticateAsClient($server)

try {
    # CONNECT: MQTT 3.1.1, usuario e senha, keep-alive 60s. Usuario no CloudAMQP = "vhost:usuario".
    $connect = (Get-Str 'MQTT') + [byte[]]@(4, 0xC2, 0, 60) +
        (Get-Str "pub-ps-$([guid]::NewGuid().ToString('N').Substring(0, 8))") +
        (Get-Str "${vhost}:${user}") + (Get-Str $password)
    $packet = Get-Packet 0x10 $connect
    $ssl.Write($packet, 0, $packet.Length)
    $ack = New-Object byte[] 4
    [void]$ssl.Read($ack, 0, 4)
    if ($ack[0] -ne 0x20 -or $ack[3] -ne 0) { throw "Broker recusou a conexao (codigo $($ack[3])). Confira usuario e senha." }

    $packetId = 0
    $temp = 25.0
    $umid = 60.0
    for ($i = 1; $i -le $Quantidade; $i++) {
        $temp = [math]::Min(35.0, [math]::Max(18.0, $temp + ((Get-Random -Minimum -200 -Maximum 201) / 100.0)))
        $umid = [math]::Min(90.0, [math]::Max(30.0, $umid + ((Get-Random -Minimum -400 -Maximum 401) / 100.0)))
        # ts espalhado de minuto em minuto, terminando agora: o grafico fica com uma linha do tempo.
        $ts = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds() - (($Quantidade - $i) * 60)
        $leituras = @(
            @{ sensor = 'temp1'; valor = [math]::Round($temp, 1); ts = $ts },
            @{ sensor = 'umid1'; valor = [math]::Round($umid, 1); ts = $ts }
        )
        foreach ($leitura in $leituras) {
            $json = $leitura | ConvertTo-Json -Compress
            # QoS 1: o broker confirma (PUBACK) e guarda a mensagem para assinante offline com sessao persistente.
            $packetId++
            $payload = (Get-Str $Topico) + [byte[]]@([math]::Floor($packetId / 256), ($packetId % 256)) +
                [Text.Encoding]::UTF8.GetBytes($json)
            $packet = Get-Packet 0x32 $payload
            $ssl.Write($packet, 0, $packet.Length)
            $puback = New-Object byte[] 4
            $read = 0
            while ($read -lt 4) {
                $n = $ssl.Read($puback, $read, 4 - $read)
                if ($n -eq 0) { throw 'Broker fechou a conexao antes de confirmar a publicacao.' }
                $read += $n
            }
            if ($puback[0] -ne 0x40) { throw 'Resposta inesperada do broker (esperado PUBACK).' }
            Write-Host "$Topico  $json"
        }
        if ($IntervaloMs -gt 0) { Start-Sleep -Milliseconds $IntervaloMs }
    }
    $ssl.Write([byte[]]@(0xE0, 0), 0, 2)
}
finally {
    $ssl.Dispose()
    $tcp.Close()
}
