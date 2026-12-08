@echo off
echo [start-frontend] Starting Vite dev server on port 3000...
cd /d "%~dp0frontend"
if not exist "node_modules" (
    call npm install
)
call npm run dev
