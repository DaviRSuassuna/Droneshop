---
numero: 59
titulo: "[infra] Deploy de produção"
labels: ["tipo:chore", "trilha:b"]
fase: null
---

## Contexto
Saiu do escopo da #57. Publicar a API e o frontend num servidor, com banco próprio e HTTPS.

## Escopo
- [ ] `frontend/Dockerfile` (build do Angular servido por Nginx)
- [ ] `compose.prod.yaml` com Postgres, API (`Dockerfile.jvm`) e front atrás de proxy reverso (Caddy ou Nginx) com HTTPS
- [ ] `%prod` lê as credenciais de variáveis de ambiente (`QUARKUS_DATASOURCE_*`, chaves JWT, Resend, `AERIA_ASAAS_TOKEN`, `AERIA_ASAAS_WEBHOOK_TOKEN`, agregador de frete). Senhas ficam fora do `application.properties`
- [ ] `.env.example` com as variáveis, sem valores reais
- [ ] `.github/workflows/deploy.yml`: na `main`, builda as imagens, envia ao servidor por SSH e sobe o compose
- [ ] Rulesets: check de deploy na `main`
- [ ] README com o passo a passo de configuração do servidor

## Davi faz
- Escolher e criar o servidor, apontar o domínio
- Gerar a chave SSH e cadastrar os secrets do repositório (`SSH_HOST`, `SSH_USER`, `SSH_KEY` e as variáveis do `.env`)

## Fora do escopo
- Escala, alta disponibilidade e monitoramento

### Trilha

**B**, posição 20 de 20. Anterior: #60. Próxima: nenhuma (é a última). Guia: [`docs/agentes/README.md`](https://github.com/DaviRSuassuna/droneshop/blob/develop/docs/agentes/README.md).
