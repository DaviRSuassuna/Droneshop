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

if ! command -v gzip >/dev/null; then
    printf 'Instale o gzip e disponibilize gzip no PATH.\n' >&2
    exit 1
fi

export LC_ALL=C
umask 077
diretorio=deploy/backups
mkdir -p -- "$diretorio"
data=$(date -u +%Y%m%d-%H%M%S)
temporario=
trap 'if [[ -n "$temporario" ]]; then rm -f -- "$temporario"; fi' EXIT

for banco in droneshop keycloak; do
    destino="$diretorio/aeria-$banco-$data.sql.gz"
    temporario=$(mktemp "$diretorio/.aeria-$banco.XXXXXX")
    "${compose[@]}" exec -T postgres sh -ec '
        case "$1" in
            droneshop) usuario=$POSTGRES_USER ;;
            keycloak) usuario=$KEYCLOAK_DB_USER ;;
        esac
        exec pg_dump --no-password --clean --if-exists --username "$usuario" --dbname "$1"
    ' sh "$banco" | gzip -c > "$temporario"
    mv -f -- "$temporario" "$destino"
    temporario=
    printf '%s\n' "$destino"

    arquivos=("$diretorio"/aeria-"$banco"-????????-??????.sql.gz)
    excedentes=$(( ${#arquivos[@]} - 14 ))
    if (( excedentes > 0 )); then
        rm -- "${arquivos[@]:0:excedentes}"
    fi
done
