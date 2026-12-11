# Endpoints da API

Mapa de todas as rotas que o frontend (admin e storefront) precisa, por módulo, com a issue que entrega cada uma. O contrato detalhado de cada rota (corpo, resposta, erros) está na seção **Contrato de API** da issue, versionada em [`docs/issues/`](issues/); os testes (`backend/src/test/README.md`) seguem esse contrato.

- **pronto**: existe no código e tem teste (`@Tag("base")`).
- **a fazer**: rota com contrato fechado na issue e testes já escritos (etiqueta `issue-N`), aguardando o código.

As telas citadas são as do [protótipo](design/README.md).

## Convenções

| Tema | Regra |
|---|---|
| Formato | JSON. CPF, CNPJ, CEP e telefone trafegam só com dígitos; a máscara é do front |
| Listagem | `?page=0&pageSize=10` (padrão 10). Resposta `PageResponse`: `items`, `page`, `pageSize`, `totalItems`, `totalPages`. Não há rota `/count` |
| Referências | No corpo, chave estrangeira é `idXxx` (`idStatus`, `idCategoria`, `idMarca`...); na resposta, o relacionamento vem aninhado (`produto.marca.nome`). Filtros por relacionamento usam o mesmo nome (`?idCategoria=`) |
| Enums | Todo enum de domínio tem id e nome (D31). O corpo envia `idXxx`; a resposta traz `xxx: {id, nome}`. Os valores ficam numa rota pública de leitura em kebab-case (`/status-marca`, `/tipos-movimento`, `/papeis-administrativos`...), com ids a partir de 1 na ordem do diagrama |
| Dinheiro | Número JSON sempre com duas casas (`BigDecimal` com escala 2), inclusive zero (`0.00`) |
| Sucesso | `GET` e `POST` 200 com o registro; `PUT` e `DELETE` 204 |
| Erros (formato Problem) | 400 validação (`errors[].field`), 401 sem login ou token inválido, 403 sem permissão, 404 não existe ou rota desconhecida (D22), 405 método que a rota não tem, 409 em uso (D24) ou transição de estado inválida (D30), 503 integração externa fora. A API não usa 422 |
| Referência | O projeto SGA do professor é a fonte da verdade para o formato das rotas, paginação, DTOs, mappers e enums |
| Exclusão | excluir o que não existe responde 404 (D22) |
| Rascunho | `RASCUNHO` (id 1) aceita campos vazios; obrigatórios só ao publicar (D21, D28) |
| Rotinas | Rotinas agendadas também rodam por `POST /admin/rotinas/{nome}?referencia=` (D33) |
| Integrações | Asaas e agregador de frete têm REST Client com URL configurável; nos testes apontam para falsos em `src/test` (D34). O e-mail sai por SMTP (Gmail, D57) e nos testes cai na caixa falsa do Quarkus (`MockMailbox`) |
| Autenticação | Bearer JWT emitido pelo Keycloak (D56). Rotas administrativas exigem ADMINISTRATIVO (também concedido por ADMIN) e a permissão local do módulo. Rotas de conta exigem CLIENTE. Falhas de autenticação e autorização respondem 401 e 403 em Problem. |
| Prefixos | cadastro do admin na raiz (`/marcas`); leitura pública da loja em `/loja`; dados do cliente logado em `/conta` |

## Endereço

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET | `/estados` · `/estados/{id}` · `/estados/sigla/{sigla}` · `/estados/nome/{nome}` | select de Estado | base | pronto |
| GET | `/municipios?idEstado=` · `/municipios/{id}` · `/municipios/nome/{nome}` | select de Município | base | pronto |
| GET | `/ceps/{cep}` | preencher endereço pelo CEP (ViaCEP no backend) | base | pronto |

## Catálogo (admin)

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET POST | `/marcas` | Marcas, Cadastrar marca | base | pronto |
| GET PUT DELETE | `/marcas/{id}` | editar / excluir marca | base | pronto |
| GET | `/marcas/nome/{nome}` · `/marcas/slug/{slug}` | busca | base | pronto |
| POST | `/marcas/{id}/logo` | upload de PNG/SVG até 2 MB; atualiza `logoUrl` e substitui mídia previamente enviada | #84 | pronto |
| GET | `/status-marca` · `/status-categoria` · `/status-fornecedor` · `/status-produto` (+ `/{id}`) | selects de status | base | pronto |
| GET | `/escopos-promocao` (+ `/{id}`) | escopos PRODUTO, CARRINHO e FRETE | #14 | pronto |
| GET POST · GET PUT DELETE | `/categorias` · `/categorias/{id}` (+ `nome`, `slug`) | Categorias, Cadastrar categoria (com `idTipo` desde a #8, D39) | base / #8 | pronto |
| GET POST · GET PUT DELETE | `/subcategorias?idCategoria=` · `/subcategorias/{id}` | subcategorias | base | pronto |
| GET POST · GET PUT DELETE | `/fornecedores` · `/fornecedores/{id}` (+ `nome`, `cnpj/{cnpj}`) | Fornecedores, Cadastrar fornecedor | base | pronto |
| GET | `/produtos?idTipo=&nome=&idMarca=&idCategoria=&idSubcategoria=&idStatus=` | Produtos (filtros; cada item com `tipo`) | base / #8 | pronto |
| GET · GET DELETE | `/produtos` · `/produtos/{id}` | Produtos (consulta traz os campos do tipo) | base / #7 / #8 | pronto; POST e PUT respondem 405 desde a #8 (D27) |
| GET | `/produtos/slug/{slug}` · `/tipos-produto` (+ `/{id}`) | busca por slug, select de tipo | #7, #8 | pronto |
| POST · PUT | `/drones` · `/drones/{id}` | Cadastrar drone (specs fixas, D14) | #8 | pronto |
| POST · PUT | `/acessorios` · `/acessorios/{id}` | Cadastrar acessório | #8 | pronto |
| (corpo) | `pesoItemG`, `sugerirNosCompativeis` em acessórios; `exibirEmOfertas` em kits | dados complementares do catálogo | #84 | pronto |
| (corpo) | `sku`, `preco`, `custoAquisicao`, `estoqueFisico`, `estoqueMinimo` e embalagem no próprio drone/acessório/kit; resposta com `margemPercentual` e `disponivel` | Preço, estoque e embalagem (D26, D40) | #80 | pronto (substitui a #9) |
| GET | `/produtos?busca=&idStatus=2&kit=false&idGrupo=&estoque=` | select de produto (estoque, promoção, cupom, componente de kit): `idStatus=2` lista só ATIVO, `kit=false` tira os kits; `estoque=ABAIXO_MINIMO\|ZERADO` na listagem | #80 | pronto; `/variantes` saiu (D40) |
| POST · PUT | `/kits` · `/kits/{id}` com `componentes[]` (`idProduto`, `quantidade`); resposta com `disponivel`, `pesoSobrescrito`/`dimensoesSobrescritas` | Cadastrar kit (D7, D16, D40) | #80 | pronto (substitui o kit da #10) |
| GET POST · GET PUT DELETE | `/grupos-produto?nome=&ativo=` · `/grupos-produto/{id}` | Grupos de produto (resposta com `versoes[]` e `precoAPartirDe`); no produto, `idGrupo`, `rotuloNoGrupo`, `ordemNoGrupo` | #80 | pronto |
| (corpo) | `idsCompativeis[]` no acessório; resposta com `compativeis[]` e, em todo produto, `acessoriosCompativeis[]` (lado recíproco) | Compatível com (D17) | #11 | pronto |
| GET · GET POST · PATCH · DELETE | `/tipos-midia` · `/produtos/{id}/midias` (multipart) · `/midias/{id}` · `/produtos/{id}/midias/ordem` · `/midias/arquivos/{nome}` | imagem e manual por upload, vídeo por URL (D29); arquivo no armazenamento S3 e download por `?download=true` (D42) | #12, armazenamento S3 | pronto; S3 a fazer |
| GET POST · GET PUT DELETE | `/promocoes?situacao=` · `/promocoes/{id}` | Promoções (abas Vigentes/Agendadas/Encerradas), Criar promoção | #14 | pronto |
| GET POST · GET PUT DELETE | `/cupons?situacao=&codigo=` · `/cupons/{id}` | Cupons, Criar cupom | #15 | a fazer |
| GET | `/cupons/{id}/usos` | Exportar usos | #15 | a fazer |

## Estoque (admin)

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET | `/estoque?situacao=&busca=&idMarca=` | Estoque: saldo por produto (físico, reservado, disponível, mínimo) | #13 | a fazer |
| GET POST | `/estoque/movimentos?idProduto=&idTipo=` | aba Movimentos; Novo movimento (origem e autor, D11) | #13 | a fazer |
| GET | `/estoque/reservas?idProduto=` | aba Reservas ativas | #23 | a fazer |
| POST | `/admin/rotinas/expirar-reservas` · `/admin/rotinas/carrinhos-abandonados` | rotinas sob demanda (D33) | #23, #24 | a fazer |
| GET POST | `/unidades?serie=&idProduto=&idStatus=&ordem=` · `/pedidos/{id}/itens/{idItem}/unidades` | Aba Números de série e vínculo na expedição (D10). `ordem=antigas` lista por ID crescente. O ID é decrescente com `ordem` ausente ou qualquer outro valor. POST do vínculo recebe `{idsUnidades}`, aceita unidades disponíveis ou já vinculadas ao mesmo item e retorna 204 | #34 | a fazer |

## Pedidos (admin)

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET | `/origens-desconto` (+ `/{id}`) | origens CUPOM e PROMOCAO de descontos em pedidos | #29 | pronto |
| GET | `/pedidos?idStatus=&dataInicio=&dataFim=&busca=` · `/pedidos/resumo-status` | Pedidos (abas com contagem por status, filtro de período) | #16 | a fazer |
| GET | `/pedidos/{id}` | Detalhe do pedido (itens, endereço congelado D12, pagamento e `entrega.urlEtiquetaFrete`). Cada item inclui `exigeNumeroSerie` (verdadeiro para drone) e `unidades` (lista de `{id, numeroSerie}` vinculados) | #16 | a fazer |
| PATCH | `/pedidos/{id}/status` | Marcar como enviado, Cancelar pedido (transição inválida 409, D30) | #17 | pronto |
| GET | `/pedidos/{id}/historico` | linha do tempo do pedido | #17 | pronto |
| GET POST · PUT | `/pedidos/{id}/rastreio` · `/pedidos/{id}/entrega/codigo-rastreio` | Rastreio (eventos) | #31 | a fazer |
| POST | `/admin/rotinas/simular-rastreio` | Avança uma etapa dos pedidos elegíveis, retornando `{processados}`. Com `?idPedido=`, avança somente o pedido informado, sem aguardar o intervalo. Retorna 404 se ele não existir e 409 se não estiver elegível | #31 | pronto |
| GET | `/pedidos/{id}/pagamentos` | pagamentos do pedido | #27 | a fazer |
| GET POST | `/pedidos/{id}/nota-fiscal` | NF-e de venda pelo PlugNotas sandbox (`aeria.nfe.provedor=plugnotas` com token), com emissão simulada como reserva (`aeria.nfe.provedor=simulado` ou sem token). A devolução é simulada. A nota inclui `situacao` (`{id, nome}`) | #35 | pronto |
| GET | `/situacoes-nota-fiscal` | Situações da NF-e (`{id, nome}`) | #35 | pronto |
| POST | `/admin/rotinas/consultar-nfe` | Consulta as NF-e em processamento no PlugNotas sob demanda, retornando `{processados}` | #35 | pronto |

## Administração

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET | `/admin/dashboard?periodo=` | Visão geral: KPIs, vendas por produto, estoque baixo, pedidos pendentes | #18 | a fazer |
| GET POST · GET PUT | `/admin/usuarios?nome=&idPapel=&ativo=&page=&pageSize=` · `/admin/usuarios/{id}` | Usuários, Novo usuário; perfil 0..1 e permissões por módulo | #5 | pronto |
| GET | `/papeis-administrativos` · `/modulos-sistema` · `/admin/papeis/{id}/permissoes-padrao` | select de papel e permissões padrão por módulo | #5 | pronto |
| GET PUT | `/admin/configuracao` | parâmetros da loja (registro único) | #6 | pronto |
| GET | `/loja/configuracao` | o que a loja mostra da configuração | #21 | a fazer |
| GET | `/admin/auditoria?idUsuario=&entidade=` | Ver log de auditoria | #41 | a fazer |
| GET PUT · GET | `/admin/templates-email` · `/admin/templates-email/{codigo}` · `/admin/notificacoes` | templates editáveis e histórico de envio | #32 | a fazer |
| GET | `/admin/termos-buscados` | relatório de buscas | #43 | a fazer |

## Identidade e conta

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| POST | `/auth/login` | Recebe `email`, `senha` e `codigoOtp` opcional. Responde 200 com `accessToken`, `expiraEm` em segundos e `papeis`. Se o OTP é exigido e está ausente, responde 401 Problem com `codigo` igual a `otp-necessario` | D56 | pronto |
| POST | `/auth/cadastro` | Cria a conta e retorna 200. Sem `documento`, o perfil nasce como PF e `idTipoPessoa` pode ser omitido. Com documento, informe o tipo correspondente. Mantém os consentimentos, cria o papel CLIENTE e solicita VERIFY_EMAIL no Keycloak | D56 | pronto |
| GET | `/auth/eu` | Responde 200 com `id` local, `nome`, `email` e `papeis`. Exige Bearer | D56 | pronto |
| POST | `/auth/renovar` | Responde 200 com o mesmo corpo do login e troca o cookie. Sem cookie (visitante) responde 204 sem corpo; cookie inválido, vencido ou revogado responde 401 Problem | D56 | pronto |
| POST | `/auth/recuperar-senha` | Recebe `email`. Solicita UPDATE_PASSWORD para a conta ativa e responde 204 também para e-mail desconhecido | D56 | pronto |
| POST | `/auth/sair` | Encerra a sessão no Keycloak, solicita a revogação do refresh token e expira o cookie. Responde 204 | D56 | pronto |
| GET | `/tipos-pessoa` | Tipos de pessoa (público) | #19 | pronto |
| GET PUT | `/conta/perfil` | Perfil e dados | #19 | pronto |
| PUT | `/conta/senha` | Atualizar senha | #19 | pronto |
| GET POST · PUT DELETE · PATCH | `/conta/enderecos` · `/conta/enderecos/{id}` · `/conta/enderecos/{id}/principal` | Endereços | #19 | pronto |
| GET PUT · POST | `/conta/consentimentos` · `/conta/exclusao` | LGPD: consentimentos e exclusão/anonimização | #46 | a fazer |
| GET PUT · GET | `/conta/preferencias-notificacao` · `/descadastro/{token}` | preferências e descadastro de e-mail | #42 | a fazer |

Login e renovação enviam `aeria_refresh` com `HttpOnly; Secure; SameSite=Strict; Path=/auth`.
Envie credenciais nas chamadas de autenticação quando a origem do frontend for diferente da API.
No Compose local, o Keycloak escuta em `http://localhost:8180` e o Mailpit recebe os e-mails em `http://localhost:8025`.
Para exercitar o OTP local, cadastre a conta semente `otp@aeria.com.br` no autenticador com a chave Base32 `GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ` (TOTP de 6 dígitos, período de 30 segundos, SHA-1).
O backend em produção usa `AERIA_KEYCLOAK_URL` para a URL do realm e `AERIA_KEYCLOAK_CLIENT_SECRET` para o segredo do client.

## Loja (storefront, leitura pública)

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET | `/loja/categorias?tipo=` · `/loja/marcas?destaque=` | menu, home (marcas em destaque) | #21 | a fazer |
| GET | `/loja/produtos?categoria=&subcategoria=&marca=&precoMin=&precoMax=&alcance=&autonomia=&ordem=&page=` | Drones, Acessórios (só ATIVO, RN17; um item por grupo, "a partir de", D40). O item traz `versoes` (rótulos do grupo), `resumo` (linha de especificações do card) e `precoDe` (preço cheio quando há promoção vigente; `precoMinimo` já vem com o desconto) | #21 | a fazer |
| GET | `/loja/filtros?categoria=&tipo=` | contagens de cada filtro (facetas); `tipo` (DRONE, ACESSORIO) conta só os itens daquela página | #21 | a fazer |
| GET | `/loja/produtos/{slug}` | Produto (specs, mídias e `grupo` com as versões: `rotulo`, `slug`, `preco`, `disponivel`, D40) | #21 | a fazer |
| GET | `/loja/produtos/{slug}/compativeis` | Acessórios compatíveis; só ATIVO com `sugerirNosCompativeis=true` (#84) | #21, #84 | a fazer (#21; complemento #84 pronto) |
| GET | `/loja/ofertas` | Promoções vigentes e kits ATIVOS com `exibirEmOfertas=true`; kit retorna soma dos componentes em `precoDe` e `promocao: null` (#84) | #21, #84 | a fazer (#21; complemento #84 pronto) |
| GET | `/loja/busca?q=` | busca (registra o termo) | #43 | a fazer |
| GET | `/loja/comparar?grupo=&ids=` | comparação de especificações: versões do grupo e mais drones, até 4 (D40) | #44 | a fazer |
| GET POST | `/loja/produtos/{slug}/avaliacoes` | Avaliações (compra verificada) | #39 | a fazer |
| GET POST | `/loja/produtos/{slug}/perguntas` | perguntas e respostas | #40 | a fazer |

## Compra

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET | `/tipos-desconto-cupom` (+ `/{id}`) | tipos percentual e valor fixo | #15 | pronto |
| GET POST · GET PUT DELETE | `/cupons?situacao=&codigo=` · `/cupons/{id}` | Cadastro e consulta de cupons no admin | #15 | pronto |
| GET | `/cupons/{id}/usos` | Usos do cupom (pedido, cliente e data) | #15 | pronto |
| GET POST DELETE | `/conta/desejos` · `/conta/desejos/{idProduto}` | Lista de desejos | #22 | a fazer |
| GET POST · POST · PATCH DELETE | `/carrinho` · `/carrinho/itens` · `/carrinho/itens/{id}` (header `X-Carrinho-Token`) · `/conta/carrinho` | Carrinho anônimo por token | #24 | a fazer |
| POST | `/carrinho/reservar` | reserva ao entrar no checkout | #23 | a fazer |
| POST | `/carrinho/vincular` | junta o carrinho anônimo ao do cliente no login | #24 | a fazer |
| POST DELETE | `/carrinho/cupom` | Aplicar cupom | #25 | a fazer |
| POST · CRUD | `/frete/cotacao` · `/admin/regras-frete` | Calcular frete (CEP + itens; agregador com fallback, D4) | #30 | a fazer |
| POST | `/checkout` | Finalizar compra: cria o pedido a partir do carrinho reservado | #26, #29 | a fazer |
| POST | `/pedidos/{id}/pagamentos/checkout` | Cliente dono paga com Pix ou crédito no Asaas sandbox | #27 | entregue |
| POST | `/pedidos/{id}/pagamentos/simular-pix` | Cliente dono confirma o Pix pendente no sandbox. Habilitado no perfil `dev` | #27 | entregue |
| POST | `/pedidos/{id}/pagamentos/sincronizar` | Cliente dono envia `{ idPagamentoGateway }`. A API consulta o Asaas e devolve o pagamento atualizado | #27 | entregue |
| POST | `/webhooks/asaas` | Recebe notificação do Asaas com o header `asaas-access-token` | #27 | entregue |
| GET POST · DELETE · PATCH | `/conta/cartoes` · `/conta/cartoes/{id}` · `/conta/cartoes/{id}/padrao` | Lista, cadastra, exclui e define o cartão padrão | #28 | entregue |
| GET | `/conta/pedidos` · `/conta/pedidos/{id}` | Meus pedidos, Pedido confirmado | #29 | a fazer |

### Pagamento via Asaas (#27)

O checkout recebe `metodo` (`PIX` ou `CARTAO_CREDITO`), que deve corresponder ao método do pedido.
A cobrança usa o total do pedido. Para crédito, envie `parcelas` entre 1 e o limite do pedido e
informe um destes conjuntos de campos.

- Cartão salvo com `idCartaoSalvo`. Usa o documento e o cliente Asaas vinculados à tokenização.
- Cartão novo com `cartao { titular, numero, mesValidade, anoValidade, cvv }` e
  `titular { cpf, cep, numeroEndereco, telefone }`. Usa `titular.cpf` como documento do pagador.
  Envie `salvarCartao: true` para salvar o token após a aprovação.

No Pix, envie `documentoPagador` com CPF ou CNPJ ao criar a cobrança. Quando o campo estiver ausente,
a API usa o documento do perfil, se houver. Sem documento, retorna 400 com `errors[].field` igual a
`documentoPagador`. O campo é ignorado no pagamento com cartão.

O cadastro de cartão em `POST /conta/cartoes` também usa `titular.cpf` na tokenização. O primeiro
documento informado no pagamento ou na tokenização é gravado no perfil se o campo estiver vazio e
o documento estiver disponível. As respostas de pedido para cliente e admin incluem `documentoPagador`,
com os dígitos congelados no pedido ou `null` quando ainda não há documento gravado nele.

A resposta 200 inclui `status { id, nome }` e, quando disponíveis, `idPagamentoGateway`,
`detalheStatus` e `ticketUrl`. O Pix pendente inclui `qrCode` (copia e cola) e `qrCodeBase64`.
Uma cobrança recusada pelo Asaas retorna 200 com status `RECUSADO` e omite `idPagamentoGateway`.
Entradas inválidas retornam 400 com o campo em `errors[].field`. Pedido inexistente ou de outro cliente
retorna 404. Pedido fora de aguardo retorna 409. Falha 5xx ao criar a cobrança retorna 502, sem reenvio automático.

`POST /pedidos/{id}/pagamentos/simular-pix` dispensa corpo e devolve o pagamento atualizado.
A rota retorna 404 com a simulação desabilitada e 409 quando o pedido carece de um Pix pendente.

`POST /webhooks/asaas` usa `payment.id` do corpo para consultar o pagamento no gateway e aplicar
o status. O header `asaas-access-token` deve corresponder a `AERIA_ASAAS_WEBHOOK_TOKEN`.
A resposta é 401 se o token estiver ausente ou inválido.

### Cadastro de cartão (#28)

`POST /conta/cartoes` exige os mesmos objetos `cartao` e `titular` do checkout.
O backend tokeniza o cartão no Asaas e devolve 200 com `id`, `ultimosDigitos`,
`bandeira`, `validade` e `padrao`. Uma recusa na tokenização retorna 400 com `errors[].field = "cartao"`.

## Pós-venda e atendimento

| Método | Rota | Uso | Issue | Situação |
|---|---|---|---|---|
| GET POST · GET | `/conta/devolucoes` · `/conta/devolucoes/{id}` | pedir devolução ou troca | #37 | a fazer |
| GET · PATCH | `/admin/devolucoes` · `/admin/devolucoes/{id}/status` | tratar devolução | #37 | a fazer |
| POST · GET | `/pagamentos/{id}/estorno` · `/pagamentos/{id}/estornos` | estorno total ou parcial | #36 | a fazer |
| POST | `/chamados` | Suporte: Enviar chamado | #38 | a fazer |
| GET · GET POST | `/conta/chamados` · `/chamados/{id}/mensagens` | histórico do chamado | #38 | a fazer |
| GET · PATCH | `/admin/chamados` · `/admin/avaliacoes/{id}` · `/admin/perguntas/{id}` | atendimento e moderação | #38, #39, #40 | a fazer |

## Rotas que as telas pedem (issues novas, D36)

Estas rotas não tinham issue. Viraram duas issues novas, com contrato em `docs/issues/061.md` (#61) e `docs/issues/nova-empresas.md`.

| Tela / ação | Rota | Issue |
|---|---|---|
| Contagem de produtos nas listagens de marca, categoria e fornecedor | campo derivado `quantidadeProdutos` na resposta (implementado) | #61 |
| Produtos: Ativar, Inativar, Reajustar preço, Mover subcategoria (em lote) | `PATCH /produtos/lote` (implementado) | #61 |
| Categorias: Reordenar | `PATCH /categorias/ordem` (implementado) | #61 |
| Exportar CSV (marcas, fornecedores, produtos, estoque, pedidos) | `GET .../exportar` (implementado) | #61 |
| Pedidos: Imprimir etiqueta | `GET /pedidos/{id}/etiqueta` (PDF local; 409 sem endereço congelado) | #61 |
| Empresas: Solicitar proposta | `POST /leads-empresas` | empresas |
| Dashboard: comparação, vendas por dia, aguardando ação, mais vendidos | campos novos em `GET /admin/dashboard` | dashboard-indicadores |
| Dashboard: Exportar relatório | `GET /admin/dashboard/exportar` | dashboard-indicadores |
| Pedidos: indicadores do topo | `GET /pedidos/indicadores` | pedidos-painel |
| Pedidos: busca por CPF/CNPJ, filtro e coluna de pagamento | `GET /pedidos?busca=&idMetodoPagamento=` | pedidos-painel |
| Pedidos: Imprimir etiquetas (em lote) | `POST /pedidos/etiquetas` | pedidos-painel |
| Marca: logo por arquivo | `POST /marcas/{id}/logo` | catalogo-complementos |
| Acessório: peso do item, sugerir nos compatíveis; Kit: exibir em Ofertas | campos `pesoItemG`, `sugerirNosCompativeis`, `exibirEmOfertas` | catalogo-complementos |
| Perfil: Drones registrados | `GET /conta/drones` · `PATCH /conta/drones/{idUnidade}` | meus-drones |
| Favoritos: queda de preço, mover tudo para o carrinho, compartilhar | `POST /conta/desejos/mover-para-carrinho` · `POST DELETE /conta/desejos/compartilhar` · `GET /loja/listas/{token}` | favoritos-compartilhar |
| Suporte: temas e perguntas frequentes | nenhuma (texto fixo no front) | suporte-faq |
| Miniatura do produto em todas as listagens; fotos na carga de dados | campo `imagemPrincipal` nos produtos | imagem-produto |

As linhas a partir do dashboard vieram da revisão do protótipo novo (D38) contra as issues; contratos em `docs/issues/nova-*.md`.

## Protótipo × modelo

Resolvido pela D36 (o modelo vence): "Categoria pai" saiu das telas de categoria; "Inscrição estadual", "Observações internas" e "Disponível para vincular" saíram do cadastro de fornecedor; telefone, equipe, observações, foto e o status "Suspenso" saíram do cadastro de usuário (D35).

Resolvido pela #83: as permissões do cadastro de usuário passaram a ser por módulo (os 8 de `ModuloSistema`) e "Salvar rascunho" saiu (usuário não tem rascunho, exceção à D28 registrada na D35); o filtro "Canal" e as parcelas saíram da listagem de pedidos e o card "Conversão" saiu do dashboard, porque o modelo não tem canal, parcelamento nem registro de visitas.

Subcategoria em RASCUNHO aceita nome e categoria vazios (D21); a resposta traz `categoria: null` enquanto não houver vínculo. ATIVA/INATIVA exige nome e `idCategoria`. Produto só seleciona subcategoria com categoria definida.
