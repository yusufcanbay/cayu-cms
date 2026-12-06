> English translation of [project_md/installation-windows.md](../../project_md/installation-windows.md). The German original is authoritative.

# Installation on Windows

On Windows, CaYu runs in **WSL 2**, a Linux inside Windows. Docker and the scripts run there exactly as on Linux.
This guide takes you up to the start; after that, continue with the [Linux guide](installation.md) (from
"A. Try it out on your own computer").

It is meant for **trying things out on your own computer**. For a website on the internet, use a Linux server
(way B of the Linux guide).

## What the computer needs

- Windows 10 or 11, 64-bit.
- At least 8 GB of RAM and about 15 GB of free space.
- **Virtualization enabled:** Task Manager → Performance → CPU → "Virtualization: Enabled". If it says
  "Disabled", enable "Intel VT-x" or "AMD-V" (often "SVM") in the BIOS/UEFI.

`winver` shows which Windows you have (Windows key, type `winver`, Enter). The way depends on it:

| Windows                                   | Way                                                      |
|-------------------------------------------|----------------------------------------------------------|
| Windows 11 23H2 or newer                  | **Way 1:** Docker Desktop                                |
| Windows 10 22H2 (build 19045)             | **Way 1:** Docker Desktop                                |
| older Windows 10 (from 2004, build 19041) | **Way 2:** Docker directly in Linux (or update Windows first) |
| even older                                | update Windows first                                     |

A Windows update is worth it anyway: Windows 10 before 22H2 no longer gets security updates.

## Step 1: Set up WSL 2 and Debian

Open PowerShell **as administrator**: Start → type "PowerShell" → right-click → "Run as administrator".
Use the normal "Windows PowerShell", not the one with "(x86)".

```powershell
wsl --install -d Debian
```

Then restart. Debian opens by itself (otherwise via the Start menu) and asks for a user name (lowercase,
no spaces) and a password. No characters appear while typing the password; that is normal.

Ubuntu works the same way: `wsl --install -d Ubuntu`.

### If `wsl --install` does not work

If PowerShell reports "The term 'wsl' is not recognized" or "Invalid command line option: --install", the
WSL is too old for `--install`. Then do it by hand:

1. In PowerShell as administrator:
   ```powershell
   dism.exe /online /enable-feature /featurename:Microsoft-Windows-Subsystem-Linux /all /norestart
   dism.exe /online /enable-feature /featurename:VirtualMachinePlatform /all /norestart
   ```
2. Restart.
3. Install the kernel update for WSL 2: open https://aka.ms/wsl2kernel, download the "WSL2 Linux kernel update package
   for x64 machines", run `wsl_update_x64.msi`.
4. In PowerShell as administrator:
   ```powershell
   wsl --set-default-version 2
   ```
   If you get "WSL 2 requires an update to its kernel component", step 3 is still missing.
5. Install **Debian** from the **Microsoft Store** (search for "Debian", publisher "The Debian Project"), open it and
   create the user. If the Store does not work: download https://aka.ms/wsl-debian-gnulinux and in PowerShell run
   `Add-AppxPackage .\<file name>` in the download folder.

### Check

```powershell
wsl -l -v
```

For Debian, the VERSION column must show a **2**. If it shows a 1:

```powershell
wsl --set-version Debian 2
```

Docker does not run under WSL 1.

## Step 2: Docker

### Way 1: Docker Desktop (Windows 10 22H2, Windows 11 23H2 or newer)

1. Open https://www.docker.com/products/docker-desktop/, "Download for Windows – AMD64" (ARM machines: "ARM64").
2. Run the installer, leave **"Use WSL 2 instead of Hyper-V"** checked, restart at the end.
3. Start Docker Desktop, accept the terms. You do not have to sign in. At the bottom left it must say "Engine running".
4. Gear icon (Settings) → **Resources → WSL Integration** → turn on the switch for **Debian** → "Apply & restart".
5. Close Debian and open it again.

If the installer reports "We've detected that you have an incompatible version of Windows", Windows is too old: update
Windows or use way 2.

### Way 2: Docker directly in Debian (without Docker Desktop)

Also works with older Windows 10, as long as Debian runs under WSL 2. In the Debian window:

```bash
sudo apt update && sudo apt install -y ca-certificates curl
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER
```

Close Debian, run `wsl --shutdown` in PowerShell, open Debian again. Then start the service:

```bash
sudo service docker start
```

Under WSL, Docker does not start by itself: enter this command once after every Windows restart.

If the service dies right away ("Cannot connect to the Docker daemon", although it just reported "Starting Docker"),
it is usually because of iptables:

```bash
sudo update-alternatives --set iptables /usr/sbin/iptables-legacy
sudo update-alternatives --set ip6tables /usr/sbin/ip6tables-legacy
sudo service docker restart
```

### Check

```bash
docker run --rm hello-world
```

If "Hello from Docker!" appears, Docker is ready. On "permission denied": `newgrp docker` or reopen Debian.

## Step 3: Get CaYu and start it

Everything in the **Debian window**:

```bash
sudo apt install -y git curl openssl
cd ~
git clone https://codeberg.org/cayu-cms/cayu-cms.git
cd cayu-cms
scripts/docker.sh up          # the first build takes a few minutes
scripts/docker.sh demo        # demo content, if you like
scripts/docker.sh setup-code  # code for the first admin
```

Open in the **Windows browser**:

- Website: http://localhost:8480/
- Admin: http://localhost:8480/admin/, enter the code there.

You can sign in with a passkey (Windows Hello or your phone) or with a password and app code.

How to continue (commands, backups, if something does not work) is in the [Linux guide](installation.md) from
"Important commands".

## What to watch out for

- **Clone into the Linux folder** (`~`, i.e. `/home/<name>`), not under `/mnt/c/…` and not with Git for Windows. Git for
  Windows often turns the scripts' line endings into CRLF, and then Bash aborts with `$'\r': command not found`. Under
  `/mnt/c` the build is also very slow.
- **Commands in the Debian window**, not in PowerShell or Git Bash: the scripts are Bash scripts for Linux.
- **After a Windows restart:** way 1 starts Docker Desktop by itself. With way 2, first
  `sudo service docker start`, then `cd ~/cayu-cms && scripts/docker.sh up`.
- **Port 8480** must not already be in use by another program.
