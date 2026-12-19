# Alpha for Windows Desktop

A lightweight pitch-black & cyan **Alpha** character popup for Windows 10/11 that stays on standby and pops up in the bottom-right corner whenever you say **"Alpha"** (ignoring all other speech).

## Quick Start on Windows
1. Install **Python 3.10+** from https://www.python.org (check **"Add Python to PATH"**).
2. Double-click `start_alpha.bat` (or run in PowerShell/CMD):
   ```bat
   pip install -r requirements.txt
   python alpha_desktop.py
   ```
3. Say **"Alpha"** or **"Alpha, open Chrome"** / **"Alpha, remind me to stretch in 10 minutes"** and the animated Alpha character pops up on your desktop.

## Optional: Build a Standalone `.exe` on Windows
```bat
pip install pyinstaller
pyinstaller --onefile --windowed --name Alpha alpha_desktop.py
```
The compiled `Alpha.exe` will appear in `dist\Alpha.exe`.
