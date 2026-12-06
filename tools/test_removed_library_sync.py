"""Regression guard for removing Library Sync entry points and old upgrade jobs."""
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

def source(path):
    return (ROOT / path).read_text(encoding="utf-8")

settings = source("composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/home/SettingScreen.kt")
search = source("composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/other/SearchScreen.kt")
activity = source("androidApp/src/main/java/com/maxrave/simpmusic/MainActivity.kt")
app = source("androidApp/src/main/java/com/maxrave/simpmusic/SimpMusicApplication.kt")
worker = source("androidApp/src/main/java/com/maxrave/simpmusic/service/sync/LibrarySyncWorker.kt")
desktop = source("composeApp/src/jvmMain/kotlin/com/maxrave/simpmusic/DesktopApp.kt")
recorder = source("core/data/src/commonMain/kotlin/com/maxrave/data/librarysync/SyncChangeRecorder.kt")
assert "LibrarySyncDialog(" not in settings and "library_sync_title" not in settings
assert "SimpMusicChartButton(" not in search and "chart.simpmusic.org" not in search
assert "syncLibraryIfDue" not in activity and ".syncNow()" not in activity
assert 'cancelUniqueWork("LibrarySyncWorker")' in app and "observeAndSchedule()" not in app.split("// An upgraded install")[1].split("CaocConfig")[0]
assert "syncNow(" not in worker and "Result.success()" in worker
assert "LibrarySyncHostRepository" not in desktop and "LibrarySyncLoginPrompt(" not in desktop
assert "suspend fun active(): Boolean = false" in recorder
print("Removal entry-point checks passed")
