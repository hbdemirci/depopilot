@echo off
rem DepoPilot demo ortamini tek komutla acar (bkz. scripts\demo.ps1). Ornek: demo.cmd -Llm demo
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\demo.ps1" %*
