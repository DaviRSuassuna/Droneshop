# Deploy da VPS local

## Pré-requisitos

Instale o Podman com um provedor de Compose e o OpenSSL. No Windows, inicie a máquina do Podman e execute os comandos no Git Bash. Para o backup, tenha também `gzip` no PATH. Com Docker, use `docker compose` no lugar de `podman compose`.

No Windows, use o `docker-compose` como provedor do `podman compose` (`winget install Docker.DockerCompose`). O `podman-compose` (Python) não encontra os Dockerfiles que ficam fora da pasta de contexto (`deploy/backend/Dockerfile`, `deploy/nginx/Dockerfile`) e o build falha com "no Containerfile or Dockerfile specified or found". Se o `podman compose` ainda chamar o `podman-compose`, aponte o provedor na sessão:

```bash
export PODMAN_COMPOSE_PROVIDER="$LOCALAPPDATA/Microsoft/WinGet/Packages/Docker.DockerCompose_Microsoft.Winget.Source_8wekyb3d8bbwe/docker-compose.exe"
```

O Podman sem root (padrão no Windows) não publica portas abaixo de 1024. Nesse caso use a porta 8088, conforme abaixo.

## Configurar e subir

Na raiz do repositório:

```bash
bash deploy/scripts/setup-vps.sh
podman compose up -d --build
podman compose ps
curl -fsS http://localhost/api/q/health/ready
```

O setup gera o `.env` e completa senhas vazias em execuções seguintes. As senhas do banco, do Keycloak e do admin só valem na primeira subida com volumes vazios: trocar o valor no `.env` depois não altera a senha já gravada (troque no próprio serviço ou recrie os volumes, perdendo os dados). Acesse a loja em `http://localhost`. Se a porta 80 estiver ocupada ou bloqueada, configure `HTTP_PORT=8088` e `AERIA_PUBLIC_URL=http://localhost:8088` no `.env` e suba novamente. Use a URL pública configurada nos comandos de verificação.

O login inicial da loja é `admin@aeria.com.br`, com a senha de `AERIA_ADMIN_PASSWORD` no `.env`. Troque pela área da conta após entrar ou use **Esqueci minha senha** na loja, com SMTP configurado. Por padrão, o Keycloak aponta para `localhost:1025` sem servidor de e-mail. Para habilitar a recuperação, configure as variáveis `AERIA_SMTP_*` antes da primeira subida. O Keycloak importa o realm e aplica a senha inicial na primeira subida com banco novo. Em um banco já inicializado, ajuste o SMTP no próprio realm.

## Operar e atualizar

```bash
podman compose ps
podman compose logs -f
podman compose stop
```

Para atualizar, rode `git pull` e `podman compose up -d --build`. Os volumes nomeados preservam o banco e as mídias. Preserve o `.env` e evite `down -v`, que remove os volumes.

Para conferir gzip, copie a URL de um arquivo JS ou CSS com hash na aba Rede do navegador:

```bash
curl -sSI -H 'Accept-Encoding: gzip' 'URL_DO_ARQUIVO'
```

Confira o cabeçalho `Content-Encoding: gzip` em um arquivo comprimido e `Cache-Control` com `max-age=31536000` no asset com hash.

## Backup e restauração

```bash
bash deploy/scripts/backup-db.sh
```

Os arquivos `deploy/backups/aeria-<banco>-AAAAMMDD-HHMMSS.sql.gz` têm data em UTC. O script mantém os 14 mais recentes de cada banco. Guarde cópias fora do host e proteja o `.env`. Inclua o volume do RustFS no backup das mídias.

Para restaurar, mantenha apenas o Postgres em execução. Use backups da mesma execução, substitua os dois nomes de arquivo e execute na raiz. O restore substitui os objetos presentes nos dumps.

```bash
podman compose stop nginx backend keycloak
podman compose up -d postgres
set -o pipefail
gunzip -c deploy/backups/aeria-droneshop-AAAAMMDD-HHMMSS.sql.gz |
  podman compose exec -T postgres sh -c 'exec psql -X -1 -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d droneshop'
gunzip -c deploy/backups/aeria-keycloak-AAAAMMDD-HHMMSS.sql.gz |
  podman compose exec -T postgres sh -c 'exec psql -X -1 -v ON_ERROR_STOP=1 -U "$KEYCLOAK_DB_USER" -d keycloak'
```

Depois de conferir que os dois comandos de restauração terminaram com sucesso, rode `podman compose up -d`.

## VPS Linux com HTTPS

- Aponte o DNS de um domínio para a VPS e defina `AERIA_PUBLIC_URL=https://seu-dominio`.
- Use Caddy como proxy TLS ou um proxy HTTPS frontal com certificado renovado pelo Certbot. Use uma porta alternativa para o Nginx do Compose se o proxy ocupar a 80 no host. Restrinja o acesso a essa porta e preserve o esquema HTTPS e o host público nos cabeçalhos encaminhados ao backend e ao Keycloak.
- Libere no firewall apenas 80, 443 e SSH. Confira o login e os redirecionamentos pela URL pública.
- Agende o script de backup no cron e mantenha uma cópia externa dos bancos e das mídias.
- Use credenciais de TESTE segundo D2/D58. Considere credenciais de produção somente se a D2 mudar e o projeto sair do sandbox.
