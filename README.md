# My Weather App

Weather, forecast graph, alerts and natural-disaster information in one app.
Data: Open-Meteo (weather + 3-day advance warnings for the 8 divisional
cities of Bangladesh), USGS (earthquakes) and GDACS (live disaster
events: cyclone, flood, volcano, drought, wildfire). Bangladesh
disasters are highlighted in a green-red section at the top of the
Disaster page and notified 
(optional fast alerts with no persistent notification:
quake check every minute, cyclone/flood every 5 minutes).
No account needed. Places search works in Bangla and English.
Settings, favourites and recent places back up automatically every day at
9:00 pm (Asia/Dhaka) to a File Manager or Google Drive folder chosen once,
with Change Folder, Refresh and Yes/No restore in Settings.
The backup is a single file (MyWeatherApp-backup.json) overwritten
in place each time, holding the previous good backup and the newest
one as two checksum-protected slots; old timestamped backup files
still restore and are cleaned up once after migration.
