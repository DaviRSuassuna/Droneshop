#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.."

if command -v podman >/dev/null && podman compose version >/dev/null 2>&1; then
    compose=(podman compose)
elif command -v docker >/dev/null && docker compose version >/dev/null 2>&1; then
    compose=(docker compose)
else
    printf 'Compose indisponível. Confira podman compose version ou docker compose version.\n' >&2
    exit 1
fi

if ! command -v openssl >/dev/null; then
    printf 'Instale o OpenSSL e disponibilize openssl no PATH.\n' >&2
    exit 1
fi

umask 077
if [[ ! -e .env ]]; then
    cp -- .env.example .env
fi

senhas=(
    AERIA_DB_PASSWORD
    KEYCLOAK_DB_PASSWORD
    KC_BOOTSTRAP_ADMIN_PASSWORD
    AERIA_KEYCLOAK_CLIENT_SECRET
    AERIA_S3_ACCESS_KEY
    AERIA_S3_SECRET_KEY
    AERIA_ADMIN_PASSWORD
    AERIA_CLIENTE_DEMO_PASSWORD
    AERIA_RABBITMQ_PASSWORD
)
mapfile -t linhas < .env
declaracao='^[[:blank:]]*(export[[:blank:]]+)?([A-Z_][A-Z0-9_]*)[[:blank:]]*=[[:blank:]]*(.*)$'
vazio="^[[:blank:]]*((\"\"|'')[[:blank:]]*)?(#.*)?$"
alterado=false

for chave in "${senhas[@]}"; do
    indice=-1
    valor=
    for i in "${!linhas[@]}"; do
        if [[ "${linhas[i]%$'\r'}" =~ $declaracao && "${BASH_REMATCH[2]}" == "$chave" ]]; then
            indice=$i
            valor=${BASH_REMATCH[3]}
        fi
    done

    if [[ "$valor" =~ $vazio ]]; then
        segredo=$(openssl rand -hex 24)
        if (( indice < 0 )); then
            linhas+=("$chave=$segredo")
        else
            linhas[indice]="$chave=$segredo"
        fi
        alterado=true
    fi
done

if [[ "$alterado" == true ]]; then
    temporario=$(mktemp .env.XXXXXX)
    trap 'rm -f -- "$temporario"' EXIT
    printf '%s\n' "${linhas[@]}" > "$temporario"
    mv -f -- "$temporario" .env
fi

if ! chmod 600 .env 2>/dev/null; then
    printf 'O sistema não aplicou chmod 600 ao .env. Confira as permissões do arquivo.\n' >&2
fi

"${compose[@]}" config -q
printf 'Admin inicial da loja: admin@aeria.com.br\nSenha inicial em AERIA_ADMIN_PASSWORD no .env.\n'
printf 'Cliente de teste: cliente@aeria.com.br\nSenha em AERIA_CLIENTE_DEMO_PASSWORD no .env.\n'
