# Installation unter Windows

CaYu läuft unter Windows in **WSL 2**, einem Linux im Windows. Darin laufen Docker und die Skripte genau wie unter Linux.
Diese Anleitung bringt dich bis zum Start, danach geht es mit der [Linux-Anleitung](installation.md) weiter (ab
„A. Auf dem eigenen Rechner ausprobieren“).

Sie ist zum **Ausprobieren auf dem eigenen Rechner** gedacht. Für eine Website im Internet nimm einen Linux-Server
(Weg B der Linux-Anleitung).

## Was der Rechner braucht

- Windows 10 oder 11, 64 Bit.
- Mindestens 8 GB Arbeitsspeicher und etwa 15 GB freier Platz.
- **Virtualisierung eingeschaltet:** Task-Manager → Leistung → CPU → „Virtualisierung: Aktiviert“. Steht dort
  „Deaktiviert“, im BIOS/UEFI „Intel VT-x“ bzw. „AMD-V“ (oft „SVM“) einschalten.

Welches Windows du hast, zeigt `winver` (Windows-Taste, `winver` eintippen, Enter). Davon hängt der Weg ab:

| Windows                                   | Weg                                                      |
|-------------------------------------------|----------------------------------------------------------|
| Windows 11 23H2 oder neuer                | **Weg 1:** Docker Desktop                                |
| Windows 10 22H2 (Build 19045)             | **Weg 1:** Docker Desktop                                |
| älteres Windows 10 (ab 2004, Build 19041) | **Weg 2:** Docker direkt in Linux (oder erst Windows aktualisieren) |
| noch älter                                | erst Windows aktualisieren                               |

Ein Windows-Update lohnt sich ohnehin: Windows 10 vor 22H2 bekommt keine Sicherheits-Updates mehr.

## Schritt 1: WSL 2 und Debian einrichten

PowerShell **als Administrator** öffnen: Start → „PowerShell“ eintippen → Rechtsklick → „Als Administrator ausführen“.
Nimm die normale „Windows PowerShell“, nicht die mit „(x86)“.

```powershell
wsl --install -d Debian
```

Danach neu starten. Debian öffnet sich von selbst (sonst über das Startmenü) und fragt nach einem Benutzernamen (klein,
ohne Leerzeichen) und einem Passwort. Beim Tippen des Passworts erscheinen keine Zeichen, das ist normal.

Ubuntu geht genauso: `wsl --install -d Ubuntu`.

### Wenn `wsl --install` nicht klappt

Meldet die PowerShell „Die Benennung "wsl" wurde nicht erkannt“ oder „Ungültige Befehlszeilenoption: --install“, ist
das WSL zu alt für `--install`. Dann von Hand:

1. In der PowerShell als Administrator:
   ```powershell
   dism.exe /online /enable-feature /featurename:Microsoft-Windows-Subsystem-Linux /all /norestart
   dism.exe /online /enable-feature /featurename:VirtualMachinePlatform /all /norestart
   ```
2. Neu starten.
3. Das Kernel-Update für WSL 2 installieren: https://aka.ms/wsl2kernel öffnen, „WSL2-Linux-Kernel-Update-Paket für
   x64-Computer“ herunterladen, `wsl_update_x64.msi` ausführen.
4. In der PowerShell als Administrator:
   ```powershell
   wsl --set-default-version 2
   ```
   Kommt hier „WSL 2 erfordert ein Update der Kernelkomponente“, fehlt noch Punkt 3.
5. **Debian** aus dem **Microsoft Store** installieren (nach „Debian“ suchen, Anbieter „The Debian Project“), öffnen und
   den Benutzer anlegen. Geht der Store nicht: https://aka.ms/wsl-debian-gnulinux herunterladen und in der PowerShell
   `Add-AppxPackage .\<Dateiname>` im Download-Ordner ausführen.

### Prüfen

```powershell
wsl -l -v
```

Bei Debian muss in der Spalte VERSION eine **2** stehen. Steht dort eine 1:

```powershell
wsl --set-version Debian 2
```

Unter WSL 1 läuft Docker nicht.

## Schritt 2: Docker

### Weg 1: Docker Desktop (Windows 10 22H2, Windows 11 23H2 oder neuer)

1. https://www.docker.com/products/docker-desktop/ öffnen, „Download for Windows – AMD64“ (ARM-Rechner: „ARM64“).
2. Den Installer ausführen, **„Use WSL 2 instead of Hyper-V“** angehakt lassen, am Ende neu starten.
3. Docker Desktop starten, die Bedingungen annehmen. Anmelden musst du dich nicht. Unten links muss „Engine running“
   stehen.
4. Zahnrad (Settings) → **Resources → WSL Integration** → Schalter bei **Debian** einschalten → „Apply & restart“.
5. Debian schließen und neu öffnen.

Meldet der Installer „We've detected that you have an incompatible version of Windows“, ist das Windows zu alt: Windows
aktualisieren oder Weg 2 nehmen.

### Weg 2: Docker direkt in Debian (ohne Docker Desktop)

Geht auch mit älterem Windows 10, solange Debian unter WSL 2 läuft. Im Debian-Fenster:

```bash
sudo apt update && sudo apt install -y ca-certificates curl
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER
```

Debian schließen, in der PowerShell `wsl --shutdown`, Debian wieder öffnen. Dann den Dienst starten:

```bash
sudo service docker start
```

Unter WSL startet Docker nicht von selbst: diesen Befehl nach jedem Neustart von Windows einmal eingeben.

Stirbt der Dienst gleich wieder („Cannot connect to the Docker daemon“, obwohl er eben „Starting Docker“ gemeldet hat),
liegt es meist an iptables:

```bash
sudo update-alternatives --set iptables /usr/sbin/iptables-legacy
sudo update-alternatives --set ip6tables /usr/sbin/ip6tables-legacy
sudo service docker restart
```

### Prüfen

```bash
docker run --rm hello-world
```

Erscheint „Hello from Docker!“, ist Docker bereit. Bei „permission denied“: `newgrp docker` oder Debian neu öffnen.

## Schritt 3: CaYu holen und starten

Alles im **Debian-Fenster**:

```bash
sudo apt install -y git curl openssl python3
cd ~
git clone https://codeberg.org/cayu-cms/cayu-cms.git
cd cayu-cms
scripts/docker.sh up          # der erste Build dauert ein paar Minuten
scripts/docker.sh demo        # Demo-Inhalte, wenn du willst
scripts/docker.sh setup-code  # Code für die erste Admin-Person
```

Im **Windows-Browser** öffnen:

- Website: http://localhost:8480/
- Verwaltung: http://localhost:8480/admin/, dort den Code eingeben.

Anmelden kannst du dich mit einem Passkey (Windows Hello oder das Handy) oder mit Passwort und App-Code.

Wie es weitergeht (Befehle, Sicherung, wenn etwas nicht klappt), steht in der [Linux-Anleitung](installation.md) ab
„Wichtige Befehle“.

## Worauf du achten musst

- **Im Linux-Ordner klonen** (`~`, also `/home/<name>`), nicht unter `/mnt/c/…` und nicht mit Git für Windows. Git für
  Windows macht aus den Zeilenenden der Skripte oft CRLF, dann bricht Bash mit `$'\r': command not found` ab. Unter
  `/mnt/c` ist der Build außerdem sehr langsam.
- **Befehle im Debian-Fenster**, nicht in der PowerShell oder Git Bash: die Skripte sind Bash-Skripte für Linux.
- **Nach einem Neustart von Windows:** Weg 1 startet Docker Desktop von selbst. Bei Weg 2 erst
  `sudo service docker start`, dann `cd ~/cayu-cms && scripts/docker.sh up`.
- **Port 8480** darf nicht schon von einem anderen Programm belegt sein.
