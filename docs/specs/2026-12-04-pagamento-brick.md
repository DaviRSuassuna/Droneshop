# Spec: pagamento com Payment Brick do Mercado Pago (D58)

Substitui a spec do Checkout Pro (`2026-12-04-pagamento-sdk-mercadopago.md`). Decisões do Davi (04/12): Payment Brick embutido no checkout, cliente não sai do site; remover o Checkout Pro.

## Fluxo
1. Checkout da Aeria: endereço, frete, método (Cartão, Pix, Boleto) e parcelas, como hoje. Botão "Continuar para o pagamento" chama `POST /checkout` e cria o pedido.
2. Abaixo do resumo aparece o Payment Brick, restrito ao método escolhido, com o valor total do pedido e o e-mail do cliente.
3. No envio do Brick, o front manda o `formData` para `POST /pedidos/{id}/pagamentos/brick`. O backend cria o pagamento na `/v1/payments` e devolve o status.
4. Cartão aprovado: vai para `/pedido-confirmado/{id}`. Recusado: mostra o motivo e deixa tentar outro cartão no mesmo Brick. Pix/boleto: mostra o Status Screen Brick (QR Code / boleto) e consulta `sincronizar` a cada 5 s até sair de pendente.

## Fatia 1: backend
- B1. Remover o Checkout Pro: endpoint `checkout-pro`, `criarPreferencia` e registros de preferência no `MercadoPagoClient`, `CheckoutProResponseDTO`, campo `gatewayPreferenciaId` (e `.puml`), entradas do falso e testes do Checkout Pro, linhas do `docs/API.md`. Manter `sincronizar` e o webhook.
- B2. `POST /pedidos/{id}/pagamentos/brick` (CLIENTE, dono do pedido; outro cliente 404; pedido que não está aguardando pagamento 409). Corpo `PagamentoBrickRequestDTO`: `token` (cartão), `paymentMethodId` (obrigatório), `issuerId`, `installments`, `payer { email, identification { type, number } }`. Validação Bean Validation com mensagens terminadas em `(back)`.
- B3. Regras: o valor enviado ao Mercado Pago é sempre `pedido.getValorTotal()` (nunca o do front). O tipo do `paymentMethodId` precisa bater com o método do pedido: Pix só `pix`; Boleto só `bolbradesco` (ou outro `ticket`); Cartão exige `token` e `installments` entre 1 e `pedido.getParcelas()`. Senão 400 no campo. `FATURAMENTO_PJ` ou pedido sem método: 400 em `idMetodo`.
- B4. `NovoPagamento` envia `transaction_amount`, `token`, `payment_method_id`, `issuer_id`, `installments`, `external_reference` (id do pedido), `description` ("Pedido Aeria #id") e `payer` com e-mail e identificação; para boleto inclui `first_name`, `last_name` e `address` (do endereço de entrega do pedido). Cabeçalho `X-Idempotency-Key` novo por tentativa (UUID). Log de erro com o corpo da resposta (como já existe em `corpoDoErro`).
- B5. Grava o `Pagamento` vigente com `gatewayTransacaoId`, aplica o status com `aplicarStatus`/`aprovado` (SAIDA da D55 uma vez só). Resposta `PagamentoBrickResponseDTO`: `status` ({id, nome}), `idPagamentoGateway`, `detalheStatus` (status_detail do Mercado Pago), e para Pix `qrCode`, `qrCodeBase64`, `ticketUrl`; para boleto `ticketUrl` e `codigoBarras` (quando vier).
- B6. `MercadoPagoFalso`: `/v1/payments` responde conforme o `payment_method_id` (cartão aprovado por padrão; nome `OTHE` recusado, se o falso já tiver esse controle use-o), Pix pendente com `point_of_interaction.transaction_data` falso, boleto pendente com `transaction_details.external_resource_url`. Exige `X-Idempotency-Key`, `payer.email`, `external_reference`.
- B7. Testes de API com `@Tag("issue-27")`: cartão aprovado (SAIDA lançada), recusado, Pix pendente com QR, boleto pendente, valor sempre do pedido mesmo se o front mandar outro, método diferente do pedido 400, parcelas acima do pedido 400, outro cliente 404. Nenhum teste existente afrouxado; os do Checkout Pro saem junto com o endpoint.
- B8. `docs/API.md` com o endpoint novo.
- Verificação: `JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./mvnw -o -q test-compile` (sem Docker: não rodar verify).

## Fatia 2: frontend (depois da fatia 1)
- F1. Service do SDK em `core/services` que carrega `https://sdk.mercadopago.com/js/v2` uma vez e cria `new MercadoPago(publicKey, { locale: 'pt-BR' })`. `mercadoPagoPublicKey` volta aos três `environment*.ts` (valor: `TEST-a2b8f1af-920f-4b6e-9de4-b2628bc2c41d`).
- F2. Checkout: botão "Continuar para o pagamento" cria o pedido e mostra o Payment Brick num bloco da página (abaixo do resumo no celular, ao lado no desktop), com `amount` = total do pedido, `payer.email`, `paymentMethods` restrito ao método (cartão `creditCard: 'all'` e `maxInstallments` = parcelas; Pix `bankTransfer: ['pix']`; boleto `ticket: 'all'`). Tema escuro com as cores dos tokens do `DESIGN.md` via `customization.visual.style`. Remover o redirecionamento do Checkout Pro.
- F3. `onSubmit` chama o endpoint `brick`; aprovado vai para a confirmação; recusado mostra a mensagem; Pix/boleto mostram o Status Screen Brick com `paymentId` e consultam `sincronizar` a cada 5 s, levando à confirmação quando aprovar. Destruir os Bricks ao sair da página.
- F4. Meus pedidos: "Pagar" de pedido pendente leva ao checkout de pagamento do pedido existente (mesmo Brick), sem criar pedido novo.
- F5. Specs do service novo e dos métodos novos do service de pedido (método, URL, corpo). `npx ng build` uma vez no fim, com `NG_BUILD_MAX_WORKERS=1` e `VITEST_MAX_WORKERS=1`.

## Fora do escopo
Cartões salvos, webhook com endereço público, RabbitMQ.

## Decisões da fatia 2 (supervisor)
- O Brick fica num componente próprio em `storefront/compra/pagamento-brick/` (entrada: id do pedido, total, método, parcelas e e-mail; saída: pagamento aprovado ou pendente). O checkout usa esse componente depois de criar o pedido; o F4 reaproveita o mesmo componente numa página `/pedido/:id/pagamento` (fatia C), sem duplicar código. Fonte: F2 e F4 pedem "o mesmo Brick".
- Confirmação: com o Brick não existe mais `payment_id` na URL; a tela lê o pagamento do pedido e mostra o título conforme o status real (aprovado, aguardando Pix/boleto, não concluído). Nunca "Pedido confirmado" em cima de "Pagamento não concluído" (achado do teste de 04/12).
