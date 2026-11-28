-- Stremio IMDb launcher.
-- 1. Checks that Stremio 5 is installed; if not, offers the official download page.
-- 2. Starts the local helper (bundled in this app) with Stremio's own Node.js.
-- 3. Opens Stremio with --webui-url pointing at the helper.

property stremioBundleId : "com.westbridge.stremio5-mac"
property downloadURL : "https://www.stremio.com/downloads"
property port : "11480"

on run
	set webui to "http://127.0.0.1:" & port & "/"
	set stremioPath to findStremio()

	if stremioPath is "" then
		display dialog "Stremio is not installed on this Mac." & return & return & ¬
			"Stremio IMDb adds IMDb ratings to the Stremio app, so Stremio needs to be installed first." & return & return & ¬
			"Download and install Stremio, then open Stremio IMDb again." buttons {"Cancel", "Download Stremio"} ¬
			default button "Download Stremio" cancel button "Cancel" with title "Stremio IMDb" with icon caution
		open location downloadURL
		return
	end if

	set stremioVersion to do shell script "/usr/bin/defaults read " & quoted form of (stremioPath & "/Contents/Info.plist") & " CFBundleShortVersionString 2>/dev/null || echo 0"
	set majorVersion to (do shell script "echo " & quoted form of stremioVersion & " | cut -d. -f1") as integer
	if majorVersion < 5 then
		display dialog "Stremio IMDb needs Stremio 5 or newer. This Mac has Stremio " & stremioVersion & "." & return & return & ¬
			"Download the latest Stremio, then open Stremio IMDb again." buttons {"Cancel", "Download Stremio"} ¬
			default button "Download Stremio" cancel button "Cancel" with title "Stremio IMDb" with icon caution
		open location downloadURL
		return
	end if

	-- Make sure the background watcher is installed, so opening Stremio directly
	-- also loads the mod (skipped when running from the DMG).
	set resourcesDir to (POSIX path of (path to me)) & "Contents/Resources/"
	do shell script "/bin/bash " & quoted form of (resourcesDir & "install-watcher.sh") & " " & ¬
		quoted form of (POSIX path of (path to me)) & " >/dev/null 2>&1 || true"
	-- Show our icon on Stremio itself, so it's clear the modded Stremio is running.
	do shell script "/bin/bash " & quoted form of (resourcesDir & "stremio-icon.sh") & " set " & ¬
		quoted form of stremioPath & " " & quoted form of (POSIX path of (path to me)) & " >/dev/null 2>&1 || true"

	-- Start the helper unless it is already running.
	set helperJs to (POSIX path of (path to me)) & "Contents/Resources/helper/server.js"
	set nodeBin to findNode(stremioPath)
	if nodeBin is "" then
		display dialog "Could not find Node.js inside Stremio or on this Mac." buttons {"OK"} default button "OK" with title "Stremio IMDb" with icon stop
		return
	end if
	do shell script "mkdir -p \"$HOME/Library/Logs\"; /usr/sbin/lsof -iTCP:" & port & " -sTCP:LISTEN >/dev/null 2>&1 || { " & ¬
		quoted form of nodeBin & " " & quoted form of helperJs & " --exit-with-stremio >> \"$HOME/Library/Logs/StremioIMDb.log\" 2>&1 < /dev/null & }"
	do shell script "for i in $(seq 1 50); do /usr/bin/curl -s -o /dev/null " & webui & "__imdb/mod.js && exit 0; sleep 0.1; done; exit 0"

	-- Already running with the mod: bring it forward.
	try
		do shell script "/usr/bin/pgrep -f -- '--webui-url=" & webui & "'"
		tell application id stremioBundleId to activate
		return
	end try

	-- Running without the mod: restart it so the mod can load.
	if application id stremioBundleId is running then
		tell application id stremioBundleId to quit
		repeat 50 times
			if application id stremioBundleId is not running then exit repeat
			delay 0.2
		end repeat
		-- Still open (e.g. it ignored the quit while starting up): close it firmly.
		if application id stremioBundleId is running then
			do shell script "/usr/bin/pkill -x Stremio; sleep 1; /usr/bin/pkill -9 -x Stremio || true"
		end if
	end if

	do shell script "open -a " & quoted form of stremioPath & " --args --webui-url=" & webui
end run

on findStremio()
	set candidates to do shell script "{ /usr/bin/mdfind \"kMDItemCFBundleIdentifier == '" & stremioBundleId & "'\" 2>/dev/null; " & ¬
		"ls -d /Applications/Stremio.app \"$HOME/Applications/Stremio.app\" 2>/dev/null; } | grep -v '/Volumes/' | head -1"
	return candidates
end findStremio

on findNode(stremioPath)
	return do shell script "for n in " & quoted form of (stremioPath & "/Contents/MacOS/node") & ¬
		" /opt/homebrew/bin/node /usr/local/bin/node; do [ -x \"$n\" ] && echo \"$n\" && exit 0; done; echo ''"
end findNode
