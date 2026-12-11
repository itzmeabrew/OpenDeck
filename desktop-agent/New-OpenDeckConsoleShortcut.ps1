# Create a shortcut beside the agent that opens it directly in Windows Console Host.
[CmdletBinding()]
param(
    [string]$AgentPath = (Join-Path $PSScriptRoot 'target\release\opendeck-agent.exe')
)

$ErrorActionPreference = 'Stop'
$agent = Get-Item -LiteralPath $AgentPath
if ($agent.PSIsContainer -or $agent.Extension -ne '.exe') {
    throw "Expected the path to opendeck-agent.exe: $AgentPath"
}

$shortcutPath = Join-Path $agent.DirectoryName 'OpenDeck Console.lnk'
$shell = New-Object -ComObject WScript.Shell
$shortcut = $shell.CreateShortcut($shortcutPath)
$shortcut.TargetPath = Join-Path ([Environment]::SystemDirectory) 'conhost.exe'
$shortcut.Arguments = '"' + $agent.FullName + '"'
$shortcut.WorkingDirectory = $agent.DirectoryName
$shortcut.Description = 'Start OpenDeck in Windows Console Host'
$shortcut.Save()

Write-Output $shortcutPath
