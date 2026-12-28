# Builds <App>Setup.exe in out\. First build the web files: npx ng run Frontend:desktop (in Frontend).
#   ./build.ps1 -App PayslipAlcove -Version 1.1.0
param([Parameter(Mandatory)][string]$App, [Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = 'Stop'
$Www = "$PSScriptRoot\www"
Set-Location $PSScriptRoot

# Never change these: Windows uses them to recognise an installed app.
$ids = @{
  PayslipAlcove = '{{6B0F6C1E-3B52-4D0B-9C39-5F2D6E0A7C11}'
  ResumeAlcove   = '{{B2A9D3F4-77C5-4E1E-8E0B-0C4F9A5D2E22}'
  ColorAlcove = '{{9D3A7F62-4C18-4E05-B7D9-2A6F0B8E5C44}'
  PDFAlcove   = '{{E41C8A57-19D6-4B7A-A3F2-7D8B1C6E3F33}'
}
if (-not $ids[$App]) { throw "Unknown app: $App" }
if (-not (Test-Path "$Www\index.html")) { throw "No web files in $Www" }

foreach ($d in 'app', 'obj', 'bin') { if (Test-Path $d) { Remove-Item $d -Recurse -Force } }
dotnet build Desktop.csproj -c Release -o app -p:AppName=$App -p:Version=$Version --nologo -v quiet
if ($LASTEXITCODE) { throw 'The build failed' }
Get-ChildItem app -Include *.xml, *.pdb -Recurse | Remove-Item
Copy-Item $Www app\www -Recurse

# The installer program comes from NuGet, so nothing has to be installed for it.
$inno = "$PSScriptRoot\.inno"
if (-not (Test-Path "$inno\tools\ISCC.exe")) {
  Invoke-WebRequest 'https://api.nuget.org/v3-flatcontainer/tools.innosetup/6.7.3/tools.innosetup.6.7.3.nupkg' -OutFile "$PSScriptRoot\inno.zip" -UseBasicParsing
  Expand-Archive "$PSScriptRoot\inno.zip" $inno -Force
  Remove-Item "$PSScriptRoot\inno.zip"
}
& "$inno\tools\ISCC.exe" /Qp "/DAppName=$App" "/DAppId=$($ids[$App])" "/DAppVersion=$Version" setup.iss
if ($LASTEXITCODE) { throw 'The installer failed' }
Get-Item "out\${App}Setup.exe" | Select-Object Name, Length
