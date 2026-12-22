#!/usr/bin/env bash
# One-time setup of a fresh Oracle Cloud Ubuntu VM. deploy-backend.sh runs it for you over SSH
# the first time; it is safe to run again.
#   - installs Docker and the Compose plugin from Ubuntu's own packages
#   - opens ports 80 and 443 in the VM's firewall (Oracle's Ubuntu images block them by default)
#   - adds 2 GB of swap so a 1 GB VM has headroom
set -euo pipefail

if ! command -v docker >/dev/null; then
  sudo apt-get update -qq
  sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq docker.io docker-compose-v2 >/dev/null
  sudo systemctl enable --now docker
fi

# Oracle images ship iptables rules that reject everything but SSH. Allow HTTP/HTTPS before them.
for port in 80 443; do
  if ! sudo iptables -C INPUT -p tcp --dport "$port" -m state --state NEW -j ACCEPT 2>/dev/null; then
    sudo iptables -I INPUT -p tcp --dport "$port" -m state --state NEW -j ACCEPT
  fi
done
if command -v netfilter-persistent >/dev/null; then
  sudo netfilter-persistent save >/dev/null
fi

if ! swapon --show | grep -q /swapfile; then
  sudo fallocate -l 2G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile >/dev/null
  sudo swapon /swapfile
  echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
fi

mkdir -p ~/stock-tracker
echo "Server ready: $(docker --version)"
