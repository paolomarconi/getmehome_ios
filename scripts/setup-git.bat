@echo off
rem One-time setup: puts the GitHub check workflow in place and makes the first Git commit.
rem Afterwards: create an empty private repo on github.com and run the two commands printed at the end.
cd /d "%~dp0.."
if not exist ".github\workflows" mkdir ".github\workflows"
copy /y "scripts\ios-workflow.yml" ".github\workflows\ios.yml" >nul || goto :fail
if not exist ".git" git init -b main || goto :fail
git add . || goto :fail
git update-index --chmod=+x gradlew
git commit -m "Get Me Home! for iPhone" || goto :fail
echo.
echo Done. Now create an EMPTY private repository on github.com (e.g. getmehome-ios), then run:
echo    git remote add origin https://github.com/YOUR-NAME/getmehome-ios.git
echo    git push -u origin main
pause
exit /b 0
:fail
echo Something went wrong - copy the messages above to Claude.
pause
exit /b 1
