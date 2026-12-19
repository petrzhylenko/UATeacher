// SP-KDE K12 KWin script (Plasma 6 API). Logs the active window and pins "UAT-LOCK" windows.
function report(w) {
    if (!w) { console.info("UATPROBE active none"); return; }
    console.info("UATPROBE active class=" + w.resourceClass + " pid=" + w.pid + " desktopFile=" + w.desktopFileName);
}
function lockify(w) {
    if (!w || String(w.caption).indexOf("UAT-LOCK") !== 0) return;
    w.keepAbove = true;
    w.fullScreen = true;
    w.skipSwitcher = true;
    w.skipTaskbar = true;
    w.skipPager = true;
    w.onAllDesktops = true;
    console.info("UATPROBE lockified pid=" + w.pid);
}
workspace.windowActivated.connect(report);
workspace.windowAdded.connect(lockify);
report(workspace.activeWindow);
