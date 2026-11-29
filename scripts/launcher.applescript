-- Stremio Plus launcher.
-- 1. Checks that Stremio 5 is installed; if not, offers the official download page.
-- 2. Starts the local helper (bundled in this app) with Stremio's own Node.js.
-- 3. Opens Stremio with --webui-url pointing at the helper, and --server-url
--    pointing at the streaming server the helper runs (so downloads keep going
--    after Stremio is closed).
-- 4. Opens stremio:// links (it is their default app), so a link starts Stremio with
--    the mod straight away instead of plain Stremio being restarted.

property stremioBundleId : "com.westbridge.stremio5-mac"
property plusBundleId : "io.github.iamalisufyan.stremio-plus"
property downloadURL : "https://www.stremio.com/downloads"
property port : "11480"
property serverURL : "http://127.0.0.1:11470/"

on run
	launchStremio("")
end run

on open location linkURL
	launchStremio(linkURL)
end open location

on launchStremio(linkURL)
	set webui to "http://127.0.0.1:" & port & "/"
	set stremioPath to findStremio()

	if stremioPath is "" then
		display dialog "Stremio is not installed on this Mac." & return & return & ¬
			"Stremio Plus adds features to the Stremio app, so Stremio needs to be installed first." & return & return & ¬
			"Download and install Stremio, then open Stremio: it opens with the mod." buttons {"Cancel", "Download Stremio"} ¬
			default button "Download Stremio" cancel button "Cancel" with title "Stremio Plus" with icon caution
		open location downloadURL
		return
	end if

	set stremioVersion to do shell script "/usr/bin/defaults read " & quoted form of (stremioPath & "/Contents/Info.plist") & " CFBundleShortVersionString 2>/dev/null || echo 0"
	set majorVersion to (do shell script "echo " & quoted form of stremioVersion & " | cut -d. -f1") as integer
	if majorVersion < 5 then
		display dialog "Stremio Plus needs Stremio 5 or newer. This Mac has Stremio " & stremioVersion & "." & return & return & ¬
			"Download the latest Stremio, then open Stremio: it opens with the mod." buttons {"Cancel", "Download Stremio"} ¬
			default button "Download Stremio" cancel button "Cancel" with title "Stremio Plus" with icon caution
		open location downloadURL
		return
	end if

	-- The app was called "Stremio IMDb" before 1.5.0: move that old copy to the Trash.
	do shell script "old=/Applications/'Stremio IMDb.app'; me=" & quoted form of (POSIX path of (path to me)) & "; " & ¬
		"if [ -d \"$old\" ] && [ \"${me%/}\" != \"$old\" ]; then t=\"$HOME/.Trash/Stremio IMDb.app\"; " & ¬
		"[ -e \"$t\" ] && t=\"$HOME/.Trash/Stremio IMDb $(date +%s).app\"; mv \"$old\" \"$t\"; fi; true"

	-- Before 1.6.0 settings and logs were named "StremioIMDb": move them to the new names,
	-- keeping whichever copy of a file is newer (an older helper may still be running).
	do shell script "o=\"$HOME/Library/Application Support/StremioIMDb\"; n=\"$HOME/Library/Application Support/StremioPlus\"; " & ¬
		"if [ -d \"$o\" ]; then mkdir -p \"$n\"; rm -f \"$o/server.js\" \"$o/mod.js\" \"$o/worker-hook.js\"; " & ¬
		"for f in \"$o\"/* \"$o\"/.[!.]*; do [ -e \"$f\" ] || continue; b=$(basename \"$f\"); " & ¬
		"if [ ! -e \"$n/$b\" ] || [ \"$f\" -nt \"$n/$b\" ]; then mv -f \"$f\" \"$n/$b\"; fi; done; rm -rf \"$o\"; fi; " & ¬
		"L=\"$HOME/Library/Logs\"; for x in '' -server; do [ -f \"$L/StremioIMDb$x.log\" ] && [ ! -e \"$L/StremioPlus$x.log\" ] && " & ¬
		"mv \"$L/StremioIMDb$x.log\" \"$L/StremioPlus$x.log\"; done; true"

	-- Make sure the background watcher is installed, so opening Stremio directly
	-- also loads the mod (skipped when running from the DMG).
	set resourcesDir to (POSIX path of (path to me)) & "Contents/Resources/"
	do shell script "/bin/bash " & quoted form of (resourcesDir & "install-watcher.sh") & " " & ¬
		quoted form of (POSIX path of (path to me)) & " >/dev/null 2>&1 || true"
	-- Show our icon on Stremio itself, so it's clear the modded Stremio is running.
	do shell script "/bin/bash " & quoted form of (resourcesDir & "stremio-icon.sh") & " set " & ¬
		quoted form of stremioPath & " " & quoted form of (POSIX path of (path to me)) & " >/dev/null 2>&1 || true"

	-- Once: open stremio:// links with Stremio Plus, and offer to put Stremio Plus in the
	-- Dock in place of Stremio, so Stremio starts with the mod instead of being restarted.
	set myPath to POSIX path of (path to me)
	set setupMark to "$HOME/Library/Application Support/StremioPlus/launch-setup-done"
	if myPath does not start with "/Volumes/" then
		if (do shell script "[ -e \"" & setupMark & "\" ] && echo yes || echo no") is "no" then
			do shell script "mkdir -p \"$HOME/Library/Application Support/StremioPlus\"; touch \"" & setupMark & "\""
			do shell script "/usr/bin/osascript -l JavaScript -e " & quoted form of ¬
				("ObjC.import('CoreServices'); $.LSSetDefaultHandlerForURLScheme($('stremio'), $('" & plusBundleId & "'))") & " >/dev/null 2>&1 || true"
			set watcherSh to resourcesDir & "watcher.sh"
			if (do shell script "/bin/bash " & quoted form of watcherSh & " --dock has " & quoted form of myPath & " " & ¬
				quoted form of stremioPath & " && echo yes || echo no") is "yes" then
				set answer to button returned of (display dialog "Put Stremio Plus in the Dock in place of Stremio?" & return & return & ¬
					"Stremio then opens with Stremio Plus straight away, instead of opening and restarting. It looks and works the same." ¬
					buttons {"Not Now", "Use Stremio Plus"} default button "Use Stremio Plus" with title "Stremio Plus" with icon note)
				if answer is "Use Stremio Plus" then
					do shell script "/bin/bash " & quoted form of watcherSh & " --dock swap " & quoted form of myPath & " " & ¬
						quoted form of stremioPath & " >/dev/null 2>&1 || true"
				end if
			end if
		end if
	end if

	-- Start the helper unless it is already running.
	set helperJs to (POSIX path of (path to me)) & "Contents/Resources/helper/server.js"
	set nodeBin to findNode(stremioPath)
	if nodeBin is "" then
		display dialog "Could not find Node.js inside Stremio or on this Mac." buttons {"OK"} default button "OK" with title "Stremio Plus" with icon stop
		return
	end if
	-- Private key for the streaming server's download manager (created once, readable only by this user).
	set serverKey to do shell script "d=\"$HOME/Library/Application Support/StremioPlus\"; f=\"$d/server-key\"; " & ¬
		"[ -s \"$f\" ] || { mkdir -p \"$d\"; ( umask 077; /usr/bin/openssl rand -hex 24 > \"$f\" ); }; cat \"$f\""
	set stremioBin to stremioPath & "/Contents/MacOS"
	do shell script "mkdir -p \"$HOME/Library/Logs\"; /usr/sbin/lsof -iTCP:" & port & " -sTCP:LISTEN >/dev/null 2>&1 || { " & ¬
		"STREMIO_IMDB_SERVER_KEY=" & quoted form of serverKey & " STREMIO_IMDB_STREMIO_DIR=" & quoted form of stremioBin & " " & ¬
		quoted form of nodeBin & " " & quoted form of helperJs & " --exit-with-stremio >> \"$HOME/Library/Logs/StremioPlus.log\" 2>&1 < /dev/null & }"
	do shell script "for i in $(seq 1 50); do /usr/bin/curl -s -o /dev/null " & webui & "__imdb/mod.js && exit 0; sleep 0.1; done; exit 0"

	-- Already running with the mod: bring it forward.
	try
		do shell script "/usr/bin/pgrep -f -- '--server-url=" & serverURL & "'"
		tell application id stremioBundleId to activate
		openLink(stremioPath, linkURL)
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
		-- Wait until Stremio's own streaming server has stopped, so the helper's one takes over.
		do shell script "for i in $(seq 1 40); do /bin/ps -axo ppid=,command= | /usr/bin/awk '/MacOS\\/server\\.js/ {print $1}' | " & ¬
			"while read p; do /bin/ps -o comm= -p \"$p\"; done | /usr/bin/grep -q 'MacOS/Stremio$' || exit 0; sleep 0.25; done; exit 0"
	end if

	-- Wait for the streaming server the helper runs (Stremio's own one stops when Stremio quits).
	do shell script "for i in $(seq 1 60); do /usr/bin/curl -s -o /dev/null " & serverURL & " && exit 0; sleep 0.25; done; exit 0"

	do shell script "open -a " & quoted form of stremioPath & " --args --webui-url=" & webui & ¬
		" --server-url=" & serverURL & " --server-ipc-key=" & quoted form of serverKey
	openLink(stremioPath, linkURL)
end launchStremio

-- Hands a stremio:// link to the running (modded) Stremio.
on openLink(stremioPath, linkURL)
	if linkURL is "" then return
	repeat 50 times
		if application id stremioBundleId is running then exit repeat
		delay 0.2
	end repeat
	do shell script "open -a " & quoted form of stremioPath & " " & quoted form of linkURL
end openLink

on findStremio()
	set candidates to do shell script "{ /usr/bin/mdfind \"kMDItemCFBundleIdentifier == '" & stremioBundleId & "'\" 2>/dev/null; " & ¬
		"ls -d /Applications/Stremio.app \"$HOME/Applications/Stremio.app\" 2>/dev/null; } | grep -v '/Volumes/' | head -1"
	return candidates
end findStremio

on findNode(stremioPath)
	return do shell script "for n in " & quoted form of (stremioPath & "/Contents/MacOS/node") & ¬
		" /opt/homebrew/bin/node /usr/local/bin/node; do [ -x \"$n\" ] && echo \"$n\" && exit 0; done; echo ''"
end findNode
