# Deploy for free: Cloudflare Pages + Oracle Cloud

```
Browser ──https──> Cloudflare Pages (Angular app)
   │
   └──https / wss──> Oracle VM: Caddy (auto HTTPS) ──> Spring Boot (Docker) ──> H2 file on a volume
```

- The **frontend** is static files on Cloudflare Pages: `https://<project>.pages.dev`.
- The **backend** runs on an Oracle Always Free VM. Caddy gets a free HTTPS certificate for
  `https://<ip-with-dashes>.sslip.io`, so you don't need to buy a domain.
- The app is protected by **one password**. Each browser asks for it once.

Run all commands from the project folder in **Git Bash**. You need Node, Java and Maven, as for local development.

## 1. Create the Oracle VM (one time, about 10 minutes)

1. Sign up at <https://www.oracle.com/cloud/free/>. Choose a home region close to you, such as Mumbai or Hyderabad.
   You can't change the region later. A card is needed to verify your identity, but Always Free resources are not charged.
2. Go to **Menu → Compute → Instances → Create instance**.
   - **Image:** Canonical **Ubuntu 24.04**.
   - **Shape:** *Ampere* → `VM.Standard.A1.Flex`, 1 OCPU and 6 GB memory. All of these are free.
     If Ampere shows "out of capacity", use `VM.Standard.E2.1.Micro` instead. It also works, because the scripts add swap.
   - **Networking:** keep the defaults (a new VCN with a public subnet) and make sure **Assign a public IPv4 address** is on.
   - **SSH keys:** choose **Generate a key pair for me** and click **Save private key**.
     Move the file to, for example, `C:\Users\<you>\.ssh\oracle.key`.
   - Click **Create**. When the instance is *Running*, copy its **Public IP address**.
3. Open ports 80 and 443 in Oracle's cloud firewall:
   **Instance → Subnet link → Security → Default Security List → Add Ingress Rules**. Add two rules:
   - Source `0.0.0.0/0`, IP protocol TCP, destination port `80`
   - Source `0.0.0.0/0`, IP protocol TCP, destination port `443`

   The VM's own firewall is opened by the deploy script.

## 2. Log in to Cloudflare (one time)

1. Create a free account at <https://dash.cloudflare.com/sign-up>.
2. Choose a Pages project name. It becomes `https://<name>.pages.dev`, so it must be unique worldwide,
   for example `stock-tracker-<something>`.
3. In the `frontend` folder, run `npx wrangler login`, then click **Allow** in the browser window that opens.

## 3. Configure (one time)

```bash
./deploy/configure.sh <vm-public-ip> <pages-project-name>
```

This writes `deploy/.env` with the server address and a random **password**, then prints both.
Save the password in a password manager. `deploy/.env` stays on your PC and on the VM only.

## 4. Deploy

```bash
./deploy/deploy-backend.sh ~/.ssh/oracle.key       # build, copy to the VM, start with HTTPS
./deploy/deploy-frontend.sh <pages-project-name>   # build and publish to Cloudflare Pages
```

The first backend deploy takes a few minutes, because it installs Docker and fetches a certificate.
Then open `https://<pages-project-name>.pages.dev` and enter the password.

To update later, run the same two commands again. Your watchlist is kept in the `data` volume on the VM.

## Everyday checks

```bash
# logs
ssh -i ~/.ssh/oracle.key ubuntu@<ip> 'cd ~/stock-tracker && sudo docker compose logs --tail 100 app'
# restart
ssh -i ~/.ssh/oracle.key ubuntu@<ip> 'cd ~/stock-tracker && sudo docker compose restart app'
```

- **Change the password:** edit `APP_PASSWORD` in `deploy/.env` and run `deploy-backend.sh` again.
  Each browser will then ask for the new password.
- **The site says "Offline":** open `https://<ip-with-dashes>.sslip.io/actuator/health`. If it doesn't load, check the
  ingress rules from step 1.3, then the logs.
- **Idle reclaim:** Oracle may reclaim Always Free VMs that stay almost idle for 7 days. This app polls prices and
  news all day, so that usually doesn't happen. Upgrading the account to *Pay As You Go* removes the rule
  completely, and Always Free resources still cost nothing.

For personal tracking only. Not investment advice.
