#!/usr/bin/env bash
# Secures the server CaYu CMS runs on (Debian, Ubuntu):
#   - automatic security updates of the system; if one needs a restart, the server restarts at 4:30 (after the backup at 3:30)
#   - SSH only with a key, root only with a key — but only if this very session came in with a key, so nobody locks themselves out
#   - fail2ban: an address that keeps failing at SSH is shut out for a while (bots try thousands of names a day)
# Can run again at any time (it writes its own files and leaves the rest alone). Called by scripts/install.sh; on a server set up before:
#   scripts/secure-server.sh
# Left out on purpose: a firewall (Docker opens its ports past ufw, and nothing but 22, 80 and 443 listens).
set -euo pipefail
cd "$(dirname "$0")/.."

say() { printf '%s\n' "$*"; }
fail() { printf 'Fehler: %s\n' "$*" >&2; exit 1; }

UPDATES_ON=/etc/apt/apt.conf.d/20auto-upgrades
UPDATES_CAYU=/etc/apt/apt.conf.d/52cayu-unattended-upgrades
SSH_CAYU=/etc/ssh/sshd_config.d/10-cayu.conf
BAN_CAYU=/etc/fail2ban/jail.d/cayu.local
RESTART_TIME="04:30"

# root does it itself, anyone else through sudo
sudo=""
if [ "$(id -u)" -ne 0 ]; then
    command -v sudo > /dev/null || fail "Zum Absichern braucht es root — als root starten oder sudo einrichten."
    sudo="sudo"
fi

# writeFile path — the text from stdin, readable by everybody (as the other files there), owned by root
writeFile() {
    $sudo tee "$1" > /dev/null
    $sudo chmod 644 "$1"
}

say "Server absichern"
say ""

# 1) Automatic security updates — what unattended-upgrades takes by default: the security updates (Ubuntu), on Debian also the fixes of
# the stable release (13.1, 13.2 …, just as careful); Docker itself and big upgrades (Debian 13 → 14) stay by hand
if command -v apt-get > /dev/null; then
    if ! dpkg -s unattended-upgrades > /dev/null 2>&1; then
        say "Installiere automatische Sicherheits-Updates …"
        $sudo apt-get update -qq
        $sudo env DEBIAN_FRONTEND=noninteractive apt-get install -y -qq unattended-upgrades > /dev/null
    fi
    writeFile "$UPDATES_ON" << 'EOF'
// Written by CaYu CMS (scripts/secure-server.sh): look for updates every day and install the security updates
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
EOF
    writeFile "$UPDATES_CAYU" << EOF
// Written by CaYu CMS (scripts/secure-server.sh): if an update needs a restart (e.g. the kernel), restart at night — after the backup
// at 3:30. The website is away for about a minute; Docker starts it again (restart: unless-stopped).
Unattended-Upgrade::Automatic-Reboot "true";
Unattended-Upgrade::Automatic-Reboot-Time "$RESTART_TIME";
Unattended-Upgrade::Remove-Unused-Kernel-Packages "true";
EOF
    $sudo systemctl enable --now apt-daily.timer apt-daily-upgrade.timer > /dev/null 2>&1 || true
    say "✓ Sicherheits-Updates kommen automatisch (täglich); braucht eins einen Neustart, startet der Server um $RESTART_TIME Uhr neu."
else
    say "– Automatische Sicherheits-Updates richtet dieses Skript nur unter Debian und Ubuntu ein — bitte selbst einrichten"
    say "  (z. B. dnf-automatic unter Fedora, Rocky, Alma)."
fi
say ""

# 2) SSH only with a key — the change is safe only if a key works: so only if this session itself came in with one
#
# sessionKey — true if the SSH session this script runs in was opened with a key. sshd logs "sshd-session[pid]: Accepted publickey for
# root from 192.0.2.7 port 51234 ssh2: …" with the process id of the session's privileged process — one of the parents of this script,
# also through sudo. In tmux or screen it is no parent any more: then the client address and port from SSH_CONNECTION (kept by tmux).
sessionKey() {
    local log pid parents="" address port accepted
    # only this boot (-b): process ids start small again after each, an old login could have the id of a parent now. /var/log/auth.log
    # (rsyslog) only without a journal — it holds earlier boots too. Only the logins; -q: no "-- No entries --"
    log="$($sudo journalctl -b -q --no-pager -t sshd -t sshd-session 2> /dev/null | grep -F 'Accepted ' || true)"
    if [ -z "$log" ]; then
        log="$($sudo cat /var/log/auth.log 2> /dev/null | grep -F 'Accepted ' || true)"
    fi
    [ -n "$log" ] || return 1
    pid=$$
    while [ "${pid:-0}" -gt 1 ]; do
        parents="$parents $pid"
        pid="$(awk '/^PPid:/ {print $2}' "/proc/$pid/status" 2> /dev/null || true)"
    done
    for pid in $parents; do
        # the last login of this process id counts — with auth.log one of an earlier boot may come before it
        accepted="$(grep -F "[$pid]: Accepted " <<< "$log" | tail -1 || true)"
        if [[ "$accepted" == *"Accepted publickey for "* ]]; then
            return 0
        fi
    done
    read -r address port _ <<< "${SSH_CONNECTION:-}"
    [ -n "${port:-}" ] || return 1
    # the last login from this address and port — a password login there must not count
    accepted="$(grep -F " from $address port $port " <<< "$log" | grep -F "Accepted " | tail -1 || true)"
    [[ "$accepted" == *"Accepted publickey for "* ]]
}

# reloadSsh — the running sessions stay open
reloadSsh() {
    $sudo systemctl reload ssh 2> /dev/null || $sudo systemctl reload sshd
}

if ! command -v sshd > /dev/null && [ ! -x /usr/sbin/sshd ]; then
    say "– Kein SSH-Server gefunden — nichts zu tun."
elif [ ! -d /etc/ssh/sshd_config.d ]; then
    say "– SSH: diese Version liest kein /etc/ssh/sshd_config.d — bitte von Hand einstellen:"
    say "  PasswordAuthentication no, PermitRootLogin prohibit-password"
elif ! sessionKey; then
    say "– SSH bleibt wie es ist: diese Sitzung ist nicht mit einem SSH-Schlüssel angemeldet."
    say "  Ohne funktionierenden Schlüssel würde „nur mit Schlüssel“ Sie aussperren. So geht es:"
    say "    1. Auf Ihrem Rechner (falls noch kein Schlüssel da ist): ssh-keygen -t ed25519"
    say "    2. Schlüssel auf den Server bringen:                    ssh-copy-id $(id -un)@<Adresse dieses Servers>"
    say "    3. Mit dem Schlüssel neu anmelden und dieses Skript noch einmal starten: scripts/secure-server.sh"
else
    sshd="$(command -v sshd || echo /usr/sbin/sshd)"
    # the first value sshd reads counts — sshd_config takes sshd_config.d/*.conf at its very top, in the order of the names: 10- comes
    # before the files of the provider (e.g. 50-cloud-init.conf, which often turns passwords on)
    writeFile "$SSH_CAYU" << 'EOF'
# Written by CaYu CMS (scripts/secure-server.sh): log in only with a key — guessed passwords cannot get in any more.
# Undo: delete this file, then systemctl reload ssh
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin prohibit-password
MaxAuthTries 3
EOF
    if ! $sudo "$sshd" -t; then
        $sudo rm -f "$SSH_CAYU"
        fail "Die SSH-Einstellung ließ sich nicht prüfen (Meldung oben) — nichts geändert."
    fi
    effective="$($sudo "$sshd" -T 2> /dev/null | grep -Ei '^(passwordauthentication|permitrootlogin) ' | tr '[:upper:]' '[:lower:]')"
    if ! grep -qx 'passwordauthentication no' <<< "$effective" || grep -qx 'permitrootlogin yes' <<< "$effective"; then
        $sudo rm -f "$SSH_CAYU"
        say "– SSH: eine andere Einstellung in /etc/ssh/sshd_config hat Vorrang — nichts geändert. Bitte dort selbst eintragen:"
        say "  PasswordAuthentication no, PermitRootLogin prohibit-password"
    elif ! reloadSsh; then
        say "– SSH: die Einstellung steht in $SSH_CAYU, ließ sich aber nicht neu laden (Meldung oben) — sie gilt ab dem"
        say "  nächsten Neustart des Servers. Gleich: systemctl reload ssh"
    else
        say "✓ SSH nur noch mit Schlüssel (auch für root) — erratene Passwörter kommen nicht mehr hinein."
        say "  Wichtig: Bitte melden Sie sich jetzt in einem zweiten Fenster neu an, bevor Sie dieses schließen."
        say "  Klappt das nicht: hier  ${sudo:+sudo }rm $SSH_CAYU && ${sudo:+sudo }systemctl reload ssh"
    fi
fi
say ""

# 3) fail2ban — without passwords guessing leads nowhere anyway; this keeps the bots out of the log and off the CPU. Reads the journal
# (Debian 13 has no auth.log); the own networks are never shut out, and a key login does not fail, so nobody locks themselves out.
if command -v apt-get > /dev/null; then
    if ! dpkg -s fail2ban > /dev/null 2>&1; then
        say "Installiere fail2ban …"
        $sudo apt-get update -qq
        $sudo env DEBIAN_FRONTEND=noninteractive apt-get install -y -qq fail2ban python3-systemd nftables > /dev/null
    fi
    writeFile "$BAN_CAYU" << 'EOF'
# Written by CaYu CMS (scripts/secure-server.sh): 5 failed SSH logins within 10 minutes → shut out for 1 hour, each time again longer
# (up to a week). Undo: delete this file, then systemctl restart fail2ban
[DEFAULT]
ignoreip = 127.0.0.0/8 ::1 10.0.0.0/8 172.16.0.0/12 192.168.0.0/16
banaction = nftables-multiport
banaction_allports = nftables-allports

[sshd]
enabled = true
backend = systemd
# all of the SSH service: since OpenSSH 9.8 (Debian 13) the failures come from sshd-session, which the default match (_COMM=sshd) misses
journalmatch = _SYSTEMD_UNIT=ssh.service
maxretry = 5
findtime = 10m
bantime = 1h
bantime.increment = true
bantime.maxtime = 1w
EOF
    if $sudo systemctl enable fail2ban > /dev/null 2>&1 && $sudo systemctl restart fail2ban && sleep 2 && $sudo fail2ban-client status sshd > /dev/null 2>&1; then
        say "✓ fail2ban: wer 5-mal in 10 Minuten bei SSH scheitert, ist 1 Stunde gesperrt (bei Wiederholung länger)."
        say "  Gesperrte ansehen: ${sudo:+sudo }fail2ban-client status sshd"
    else
        say "– fail2ban ließ sich nicht starten — Meldung: ${sudo:+sudo }journalctl -u fail2ban -n 30"
    fi
else
    say "– fail2ban richtet dieses Skript nur unter Debian und Ubuntu ein."
fi
