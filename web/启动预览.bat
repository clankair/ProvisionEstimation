@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo ============================================
echo   乡镇负责人计提测算系统 - 前端演示版
echo ============================================
if not exist node_modules (
  echo 首次启动，正在安装依赖（约需数分钟）...
  call npm install --no-audit --no-fund
  if errorlevel 1 (
    echo 依赖安装失败，请确认已安装 Node.js 18+ 后重试。
    pause
    exit /b 1
  )
)
echo 正在启动本地预览服务：http://127.0.0.1:5173
start "" http://127.0.0.1:5173
call npm run dev
pause
