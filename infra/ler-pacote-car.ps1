# Le o cabecalho do DBF e caminha os registros do SHP de um pacote do
# SICAR, sem passar pelo codigo da aplicacao. Responde se a duplicata de
# feicao vem do arquivo ou do coletor.
#
# O pacote do CAR e zip dentro de zip -- um zip por camada -- entao a
# leitura desce ate tres niveis, igual ao ColetorDeFeicoes.
param(
    [string]$Pacote = "$env:USERPROFILE\Downloads\PR-4106456-77F83AEF5556483EAC4361A0DD2E6080.zip"
)

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

function LerConteudo {
    param([byte[]]$Dados, [string]$Origem, [int]$Nivel)

    if ($Nivel -gt 3) {
        Write-Host ("  [nivel maximo atingido em {0}]" -f $Origem)
        return
    }

    $recuo = ' ' * ($Nivel * 2)
    $ms = New-Object IO.MemoryStream(,$Dados)
    $zip = New-Object IO.Compression.ZipArchive($ms, [IO.Compression.ZipArchiveMode]::Read)
    try {
        Write-Host ("{0}[{1}]  {2} item(ns)" -f $recuo, $Origem, $zip.Entries.Count)

        foreach ($ent in $zip.Entries) {
            $ext = [IO.Path]::GetExtension($ent.Name).ToLower()
            if ($ext -ne '.zip' -and $ext -ne '.dbf' -and $ext -ne '.shp') {
                continue
            }

            $s = $ent.Open()
            $buf = New-Object IO.MemoryStream
            $s.CopyTo($buf)
            $s.Close()
            $d = $buf.ToArray()
            $buf.Dispose()

            if ($ext -eq '.zip') {
                LerConteudo -Dados $d -Origem $ent.Name -Nivel ($Nivel + 1)
            }

            if ($ext -eq '.dbf') {
                $reg = [BitConverter]::ToInt32($d, 4)
                $cab = [BitConverter]::ToInt16($d, 8)
                $lin = [BitConverter]::ToInt16($d, 10)
                Write-Host ("{0}  DBF  {1,-24} registros: {2}   cabecalho: {3}B   registro: {4}B" -f $recuo, $ent.Name, $reg, $cab, $lin)
            }

            if ($ext -eq '.shp') {
                $pos = 100
                $n = 0
                $info = New-Object System.Collections.ArrayList
                while (($pos + 8) -le $d.Length) {
                    $tam = ([int]$d[$pos + 4] -shl 24) -bor ([int]$d[$pos + 5] -shl 16) -bor ([int]$d[$pos + 6] -shl 8) -bor [int]$d[$pos + 7]
                    if ($tam -le 0) {
                        break
                    }
                    $ini = $pos + 8
                    $tipo = [BitConverter]::ToInt32($d, $ini)
                    $np = 0
                    $pt = 0
                    if ($tipo -eq 5 -or $tipo -eq 15 -or $tipo -eq 25) {
                        $np = [BitConverter]::ToInt32($d, $ini + 36)
                        $pt = [BitConverter]::ToInt32($d, $ini + 40)
                    }
                    $n = $n + 1
                    $null = $info.Add(("#{0}  tipo {1}  partes {2}  pontos {3}" -f $n, $tipo, $np, $pt))
                    $pos = $ini + ($tam * 2)
                }
                Write-Host ("{0}  SHP  {1,-24} registros: {2}" -f $recuo, $ent.Name, $n)
                foreach ($i in $info) {
                    Write-Host ("{0}         {1}" -f $recuo, $i)
                }
            }
        }
    } finally {
        $zip.Dispose()
        $ms.Dispose()
    }
}

if (-not (Test-Path $Pacote)) {
    Write-Host "Nao achei o pacote: $Pacote"
    exit 1
}

Write-Host "pacote: $Pacote"
Write-Host ""
LerConteudo -Dados ([IO.File]::ReadAllBytes($Pacote)) -Origem (Split-Path $Pacote -Leaf) -Nivel 0
Write-Host ""
Write-Host "Leitura do Area_do_Imovel:"
Write-Host "  'registros: 2' com 'partes 1' em cada  = o arquivo traz o poligono duas vezes."
Write-Host "  'registros: 1' com 'partes 2'          = o coletor separa partes em feicoes."