# Spec: pagamento pelo Checkout Pro do Mercado Pago (D58)

Decisão: D58 (PR #114, Checkout Pro). Hoje o checkout envia `card_tok_<timestamp>` para `POST /pedidos/{id}/pagamentos`, o backend chama `/v1/payments` e a API real recusa; a tela de confirmação diz "Tudo certo" mesmo assim.

## Fluxo novo
1. O checkout da Aeria continua igual até a escolha do método (Cartão, Pix, Boleto) e das parcelas: o desconto do Pix e o parcelamento dependem disso. Somem só os campos do cartão (número, validade, CVV, nome, CPF) e a escolha de cartão salvo.
2. `POST /checkout` cria o pedido como hoje.
3. O front chama `POST /pedidos/{id}/pagamentos/checkout-pro` e recebe `{ urlPagamento }`; redireciona o navegador para essa URL.
4. O cliente paga na interface do Mercado Pago e volta para `/pedido-confirmado/{id}` com os parâmetros que o Mercado Pago anexa (`payment_id`, `status`, `external_reference`...).
5. A tela de confirmação chama `POST /pedidos/{id}/pagamentos/sincronizar` com `{ idPagamentoGateway }` e mostra o resultado real.

## Requisitos

### Backend
- R1. `MercadoPagoClient` ganha `POST /checkout/preferences` (registro `NovaPreferencia` com `items`, `external_reference` = id do pedido, `back_urls` success/failure/pending = `{aeria.loja.url}/pedido-confirmado/{id}` (usar a propriedade que já guarda `AERIA_LOJA_URL`), `auto_return: approved`, `payer.email` do usuário logado, `payment_methods`) devolvendo `id` e `init_point`. Enviar `X-Idempotency-Key`.
- R2. `payment_methods` restringe ao método escolhido no pedido: Pix só `bank_transfer` (pix), Boleto só `ticket`, Cartão só `credit_card` com `installments` = parcelas do pedido. Use `excluded_payment_types` (o Mercado Pago não tem "incluídos").
- R3. Um único item na preferência com o **valor total do pedido** (já com descontos, frete e Pix) e título `Pedido Aeria #{id}`; o total cobrado precisa ser exatamente `pedido.getValorTotal()`.
- R4. `POST /pedidos/{id}/pagamentos/checkout-pro` (dono do pedido, papel CLIENTE): cria a preferência, grava um `Pagamento` PENDENTE vigente com o id da preferência guardado (campo novo ou o existente, diga qual) e devolve `{ urlPagamento: init_point }`. Pedido de outro cliente: 404. Pedido que não está aguardando pagamento: 409.
- R5. `POST /pedidos/{id}/pagamentos/sincronizar` com `{ idPagamentoGateway }`: consulta `GET /v1/payments/{id}`, confere que o `external_reference` é o pedido (senão 400 no campo `idPagamentoGateway`), grava o id da transação no `Pagamento` vigente e aplica o status com a mesma lógica do `webhook` atual (reaproveite: `status()` e `aprovado()`, que lança a SAIDA da D55). Idempotente: chamar duas vezes não aprova duas vezes. Devolve o pagamento.
- R6. O webhook existente passa a achar o pagamento também pelo id da transação gravado em R5. Não precisa testar webhook com endereço público.
- R7. O `POST /pedidos/{id}/pagamentos` atual (cartão com token) continua existindo e sem mudança, para não quebrar testes e o recurso de cartões salvos, que fica como está até nova decisão.
- R8. `MercadoPagoFalso` ganha `/checkout/preferences` (exige `X-Idempotency-Key`, `payer.email`, `external_reference`; devolve `init_point` falso) e permite controlar o status/`external_reference` devolvido por `GET /v1/payments/{id}`. Testes de API novos com `@Tag` da issue de pagamento já usada em `pagamento/*Test.java`, cobrindo: criação da preferência com restrição do método (R2) e valor (R3), 404 de outro cliente, sincronizar aprovado (lança SAIDA), sincronizar duas vezes, `external_reference` de outro pedido. Nenhum teste existente afrouxado.
- R9. `docs/API.md` lista os dois endpoints novos.

### Frontend
- R10. `PedidoService` (ou o service de pagamento que já existe em `core/services`) ganha `iniciarCheckoutPro(id)` e `sincronizarPagamento(id, idPagamentoGateway)`, com `*.spec.ts` cobrindo método, URL e corpo.
- R11. Checkout: remove os campos do cartão e a escolha de cartão salvo da seção de pagamento; mantém método e parcelas; o botão vira "Pagar com Mercado Pago". Ao confirmar: `POST /checkout`, depois `iniciarCheckoutPro`, depois `window.location.assign(urlPagamento)`. Falha em `iniciarCheckoutPro`: mostra o erro na tela e deixa pagar depois em Meus pedidos (o pedido já existe). Remova o código que ficar sem uso (o `card_tok_`, validação dos campos do cartão), mas **não** remova `CartaoSalvo`, `/conta/cartoes` nem a tela de cartões em Minha conta.
- R12. Tela `/pedido-confirmado/{id}`: se vier `payment_id` na URL, chama `sincronizarPagamento` e mostra conforme o status: aprovado ("Pagamento aprovado"), pendente (Pix/boleto aguardando), recusado ("Pagamento não aprovado", com link para tentar de novo em Meus pedidos). Sem `payment_id` (voltou sem pagar): mostra que o pagamento não foi concluído. Nunca "Tudo certo" sem pagamento aprovado ou pendente.
- R13. Meus pedidos: o botão de pagar de um pedido aguardando pagamento usa `iniciarCheckoutPro` e redireciona.
- R14. Os testes de componente que existirem para checkout e confirmação acompanham a mudança (ajuste do comportamento, não afrouxar asserção sem motivo). Telas seguem os tokens do `DESIGN.md` e funcionam de 360 px ao desktop.
- R15. A `mercadoPagoPublicKey` dos `environment*.ts` deixa de ser usada pelo Checkout Pro com redirecionamento: remova-a dos três arquivos.

## Fora do escopo
Remover cartões salvos, RabbitMQ, modo modal do Checkout Pro, webhook com endereço público.

## Verificação
- `cd frontend && npx ng test --watch=false` e `npx ng build` passando.
- `cd backend && ./mvnw -o test-compile` passando (sem Docker nesta máquina: não rodar `verify`).

## Decisões tomadas durante a execução
- `FATURAMENTO_PJ` não passa pelo Checkout Pro: é faturamento a prazo sujeito a análise de crédito (PRD, linha 93, e RF22). No checkout e em Meus pedidos ele segue o fluxo atual, `POST /pedidos/{id}/pagamentos` com `{ idMetodo }`, que o R7 mantém sem mudança. O endpoint `checkout-pro` responde 400 no campo `idMetodo` (ou equivalente) se o pedido for de faturamento PJ. (Supervisor, fonte: PRD)
- Saldo em conta (`account_money`) fica liberado junto com o método escolhido: a API de Preferências não permite excluí-lo e o valor cobrado é sempre o total calculado pela Aeria. Continua a API de Preferências, não a de Orders. Na sincronização, pagamento com `account_money` é tratado como o método do pedido. (Davi, 04/12)
- Pedido sem método de pagamento: `checkout-pro` responde 400 no campo `idMetodo`; nada de supor Pix. Todo pedido do checkout tem método (`CheckoutRequestDTO`, `@NotNull` em `idMetodoPagamento`). Em Meus pedidos, o fallback `?? 1` deixa de existir no caminho do Checkout Pro. (Supervisor, fonte: código)
- Casos de borda técnicos (validação, nome de campo, tratamento de erro) que não mudam regra de negócio nem escopo: o executor decide e lista no resumo final. Pergunta só para regra de negócio, escopo ou contrato público novo. (Supervisor)
