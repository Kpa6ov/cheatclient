param(
    [Parameter(Mandatory = $true)][string]$Action,
    [int]$X = 0, [int]$Y = 0,
    [int]$X2 = 0, [int]$Y2 = 0,
    [string]$Key = 'F6',
    [string]$Button = 'left',
    [string]$Prefix = 'drive'
)

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
. (Join-Path $here 'gui-drive.ps1')

switch ($Action.ToLower()) {
    'probe' {
        $p = Focus-Game
        $r = New-Object Win32Input+RECT
        [Win32Input]::GetClientRect($p.MainWindowHandle, [ref]$r) | Out-Null
        "pid=$($p.Id) title=$($p.MainWindowTitle) client=$($r.Right)x$($r.Bottom)"
    }
    'focus' { $p = Focus-Game; "focused pid=$($p.Id)" }
    'key' { Focus-Game | Out-Null; Press-Key $Key; "key $Key sent" }
    'click' { Focus-Game | Out-Null; Click-Game $X $Y $Button; "click $Button $X,$Y" }
    'drag' { Focus-Game | Out-Null; Drag-Game $X $Y $X2 $Y2; "drag $X,$Y -> $X2,$Y2" }
    'shot' {
        Focus-Game | Out-Null
        $path = Shot $Prefix
        if ($path) { $path } else { 'no fresh screenshot found' }
    }
    default { "unknown action: $Action" }
}
