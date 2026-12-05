# Delhi Route Finder (Android)

Shows a map of Delhi. The user types a source and a destination; the app shows the road distance
and approximate travel time and draws the route on the map.

Build the APK
A) GitHub Actions: push all files (including the hidden .github folder) to a new GitHub repo, open the
   Actions tab, wait for "Build APK", then download the "DelhiRoute-apk" artifact (contains app-debug.apk).
B) Android Studio: open this folder, then Build > Build APK(s).
   Output: app/build/outputs/apk/debug/app-debug.apk

Needs an internet connection on the phone (map tiles, place search, routing).
Libraries/services: osmdroid + OpenStreetMap tiles, Nominatim search, OSRM routing. No API key required.
