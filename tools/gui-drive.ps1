# Drives the Minecraft window with the real mouse/keyboard for UI verification.
# Usage: . .\tools\gui-drive.ps1 ; Focus-Game ; Press-Key F6 ; Click-Game 640 400
Add-Type -AssemblyName System.Windows.Forms

if (-not ('Win32Input' -as [type])) {
    Add-Type @"
using System;
using System.Runtime.InteropServices;
public class Win32Input {
    [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
    [DllImport("user32.dll")] public static extern void mouse_event(uint flags, uint dx, uint dy, uint data, UIntPtr extra);
    [DllImport("user32.dll")] public static extern void keybd_event(byte vk, byte scan, uint flags, UIntPtr extra);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr hWnd, out RECT rect);
    [DllImport("user32.dll")] public static extern bool ClientToScreen(IntPtr hWnd, ref POINT point);
    [DllImport("user32.dll")] public static extern IntPtr FindWindow(string cls, string title);
    [DllImport("user32.dll")] public static extern uint MapVirtualKey(uint code, uint mapType);
    public struct RECT { public int Left, Top, Right, Bottom; }
    public struct POINT { public int X, Y; }
}
"@
}

$script:GameProc = $null

function Get-GameWindow {
    $proc = Get-Process java, javaw -ErrorAction SilentlyContinue |
        Where-Object { $_.MainWindowTitle -match 'Minecraft' } |
        Select-Object -First 1
    if (-not $proc) { throw 'Minecraft window not found' }
    return $proc
}

function Focus-Game {
    $script:GameProc = Get-GameWindow
    [Win32Input]::SetForegroundWindow($script:GameProc.MainWindowHandle) | Out-Null
    Start-Sleep -Milliseconds 350
    return $script:GameProc
}

function Press-Key([string]$name, [int]$holdMs = 60) {
    $map = @{ F6 = 0x75; F2 = 0x71; F11 = 0x7A; ESC = 0x1B; ENTER = 0x0D;
              RSHIFT = 0xA1; TAB = 0x09; G = 0x47; E = 0x45; H = 0x48 }
    $vk = $map[$name.ToUpper()]
    if (-not $vk) { throw "unknown key $name" }
    $scan = [byte]([Win32Input]::MapVirtualKey([uint32]$vk, 0) -band 0xFF)
    $ext = 0
    if ($name.ToUpper() -eq 'RSHIFT') { $ext = 1 }
    [Win32Input]::keybd_event([byte]$vk, $scan, [uint32]$ext, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds $holdMs
    [Win32Input]::keybd_event([byte]$vk, $scan, [uint32](2 -bor $ext), [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 120
}

function Move-Game([int]$x, [int]$y) {
    $proc = Get-GameWindow
    if (-not $script:GameProc) { $script:GameProc = $proc }
    $point = New-Object Win32Input+POINT
    $point.X = $x; $point.Y = $y
    [Win32Input]::ClientToScreen($script:GameProc.MainWindowHandle, [ref]$point) | Out-Null
    [Win32Input]::SetCursorPos($point.X, $point.Y) | Out-Null
    Start-Sleep -Milliseconds 60
}

function Click-Game([int]$x, [int]$y, [string]$button = 'left') {
    Move-Game $x $y
    if ($button -eq 'right') { $down = 0x0008; $up = 0x0010 } else { $down = 0x0002; $up = 0x0004 }
    [Win32Input]::mouse_event($down, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 60
    [Win32Input]::mouse_event($up, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 150
}

function Drag-Game([int]$x1, [int]$y1, [int]$x2, [int]$y2, [int]$steps = 12) {
    Move-Game $x1 $y1
    [Win32Input]::mouse_event(0x0002, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 80
    for ($i = 1; $i -le $steps; $i++) {
        $nx = [int]($x1 + ($x2 - $x1) * $i / $steps)
        $ny = [int]($y1 + ($y2 - $y1) * $i / $steps)
        Move-Game $nx $ny
    }
    Start-Sleep -Milliseconds 80
    [Win32Input]::mouse_event(0x0004, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 150
}

function Shot([string]$prefix = 'drive') {
    Press-Key F6
    Start-Sleep -Milliseconds 800
    $dirs = @(
        "C:\Users\wwwKp\AppData\Roaming\ModrinthApp\profiles\Fabric 1.21.11\screenshots",
        "C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\run\screenshots"
    )
    foreach ($d in $dirs) {
        if (-not (Test-Path $d)) { continue }
        $shot = Get-ChildItem $d -Filter 'hud-debug-*.png' -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($shot -and $shot.LastWriteTime -gt (Get-Date).AddSeconds(-15)) {
            $target = Join-Path 'C:\Windows\Temp' "$prefix.png"
            Copy-Item $shot.FullName $target -Force
            return $target
        }
    }
    return $null
}
