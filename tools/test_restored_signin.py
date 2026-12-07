"""Static guard for restored sign-in routes while retaining guest and sync restrictions.
This does not replace a real build or sign-in tests with third-party services.
"""
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent

def read(name):
    return (ROOT / name).read_text(encoding='utf-8')

nav = read('composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/navigation/graph/LoginScreenGraph.kt')
settings = read('composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/home/SettingScreen.kt')
home = read('composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/home/HomeScreen.kt')
comments = read('composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/CommentsBottomSheet.kt')
player = read('composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/NowPlayingScreen.kt')
db = read('core/data/src/commonMain/kotlin/com/maxrave/data/di/DatabaseModule.kt')
repo = read('core/data/src/commonMain/kotlin/com/maxrave/data/repository/CommonRepositoryImpl.kt')
for route in ('LoginDestination', 'SpotifyLoginDestination', 'DiscordLoginDestination', 'LastfmLoginDestination'):
    assert f'screen<{route}>' in nav, f'missing route {route}'
    assert f'navController.navigate({route})' in settings, f'missing settings route {route}'
assert 'DataStoreManagerImpl(get<DataStore<Preferences>>())' in db and 'GuestDataStoreManager(' not in db
assert 'if (!signedIn)' in home and 'navController.navigate(LoginDestination)' in home
assert 'if (isLoggedIn) write() else showLogIn = true' in comments and 'onLogIn()' in comments
assert 'navController.navigate(LoginDestination)' in player
assert 'val lastfmAvailable: Boolean = isLastfmAvailable()' in read('composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/viewModel/SettingsViewModel.kt')
assert 'youTube.cookiePath = null' in repo and 'if (writeTextToFile(it, cookiePath))' in repo
assert 'youTube.cookiePath = cookiePath.toPath()' in repo
assert 'LoginSyncDialog(' not in settings and 'LibrarySyncDialog(' not in settings
assert 'accountsync' not in read('core/data/src/commonMain/kotlin/com/maxrave/data/db/SyncDao.kt')
print('Restored sign-in entry-point checks passed (static only)')
