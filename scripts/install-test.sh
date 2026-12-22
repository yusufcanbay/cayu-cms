#!/usr/bin/env bash
# A fresh "server" to try scripts/install.sh on — a Linux container with its own Docker inside (Docker in Docker), the code of this
# checkout (the committed state, as a server would get it with git clone) in /opt/cayu. The CaYu of this computer (docker.sh) is not
# touched. The website then runs on the ports 80 and 443 of this computer, under https://cayu.localhost (browsers send *.localhost to
# this computer, Caddy gives it a certificate of its own — the browser asks once whether to trust it).
#
#   scripts/install-test.sh start   the "server" made and started, the code copied in
#   scripts/install-test.sh start --clone   the code with git clone from origin instead, as a real server gets it — then docker.sh
#                                   fetches the ready-made image of that commit (scripts/release.sh) instead of building
#   scripts/install-test.sh shell   into it: then  cd /opt/cayu && scripts/install.sh   (domain: cayu.localhost, SMTP: -)
#   scripts/install-test.sh stop    everything of the test away again (the container and all in it)
set -euo pipefail
cd "$(dirname "$0")/.."

NAME=cayu-install-test
IMAGE=docker:27-dind

case "${1:-}" in
    start)
        if docker ps -a --format '{{.Names}}' | grep -qx "$NAME"; then
            echo "Der Test-Server läuft schon — neu: scripts/install-test.sh stop, dann start." >&2
            exit 1
        fi
        for port in 80 443; do
            if lsof -nP -iTCP:"$port" -sTCP:LISTEN > /dev/null 2>&1; then
                echo "Port $port ist auf diesem Rechner belegt — der Test-Server braucht 80 und 443." >&2
                exit 1
            fi
        done
        # privileged: Docker inside needs it (only for this test, never on a real server)
        docker run -d --privileged --name "$NAME" -p 80:80 -p 443:443 "$IMAGE" > /dev/null
        echo "Warte auf Docker im Test-Server …"
        for _ in $(seq 1 60); do
            docker exec "$NAME" docker info > /dev/null 2>&1 && break
            sleep 1
        done
        # what install.sh needs on a server besides Docker (Alpine: bash, ss from iproute2, getent, crontab, ssh-keygen)
        docker exec "$NAME" apk add --no-cache bash git curl iproute2 coreutils tzdata openssh-keygen > /dev/null
        if [ "${2:-}" = --clone ]; then
            # what is pushed, with .git: docker.sh knows the commit and loads its ready-made image
            docker exec "$NAME" git clone --quiet "$(git remote get-url origin)" /opt/cayu
            echo "Geklont: $(docker exec "$NAME" git -C /opt/cayu log --oneline -1)"
        else
            # the committed state, as git clone gives it — not what is changed here and not yet committed. Without .git: docker.sh
            # does not know the commit and always builds
            git archive --format=tar --prefix=cayu/ HEAD | docker exec -i "$NAME" tar -x -C /opt
        fi
        echo "Test-Server bereit. Weiter:"
        echo "  scripts/install-test.sh shell"
        echo "  cd /opt/cayu && scripts/install.sh"
        echo "Domain: cayu.localhost · SMTP-Server: - (überspringen) · danach im Browser https://cayu.localhost"
        ;;
    shell)
        docker exec -it "$NAME" bash
        ;;
    stop)
        docker rm -f "$NAME" > /dev/null 2>&1 || true
        echo "Test-Server entfernt (mit allem darin)."
        ;;
    *)
        sed -n '2,14p' "$0" | sed 's/^# \{0,1\}//'
        exit 1
        ;;
esac
