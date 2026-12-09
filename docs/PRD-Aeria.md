# PRD: Aeria Drones

**Produto:** E-commerce de drones e acessórios (storefront + painel administrativo)
**Versão do documento:** 1.8
**Status:** rascunho para validação
**Base:** protótipo de 36 telas + 8 diagramas de classes por contexto delimitado, em `diagramas/`

---

## 1. Resumo

A Aeria é uma loja online de drones e acessórios. O produto tem duas faces: uma **loja** onde o cliente pesquisa, compara especificações técnicas, compra e acompanha o pedido; e um **painel administrativo** onde a operação cadastra catálogo, controla estoque, processa pedidos, trata devoluções e atende clientes.

O que diferencia este e-commerce de uma loja genérica é a natureza do produto: drone é bem de **alto valor unitário**, com **ficha técnica extensa** que pesa na decisão de compra, **garantia** relevante e, em parte dos modelos, **registro na ANAC**. Isso implica rastreabilidade por número de série, catálogo com muitos atributos comparáveis e um pós-venda mais exigente que o de varejo comum.

**Este é um projeto de testes/estudo, não uma operação comercial real.** Isso não muda o escopo funcional nem o modelo de dados (todos os fluxos de pagamento, nota fiscal e devolução existem de ponta a ponta), mas muda como duas peças externas são resolvidas: pagamento roda em sandbox (sem dinheiro real) e a nota fiscal é simulada (sem emissão fiscal válida). Ver decisões D2 e D3.

## 2. Objetivos

1. Permitir a compra completa e autônoma, do catálogo à confirmação do pedido, sem intervenção humana.
2. Dar à operação controle sobre catálogo, estoque e pedidos sem depender de desenvolvedor.
3. Rastrear cada unidade vendida (qual número de série foi para qual cliente) para sustentar garantia e obrigações regulatórias.
4. Registrar de forma auditável quem alterou preço, estoque e status de pedido.

### Não-objetivos desta versão

- Marketplace com vendedores terceiros.
- Aplicativo móvel nativo.
- Loja física / PDV integrado.
- Vendas internacionais (moeda, idioma e tributação estrangeira).
- Assinatura ou recorrência.

## 3. Público

| Perfil | Quem é | O que precisa |
|---|---|---|
| Piloto profissional | Fotógrafo, cinegrafista, topógrafo | Especificação técnica precisa, nota fiscal, garantia |
| Piloto recreativo | Hobbista | Comparação de modelos, preço, facilidade de uso |
| Comprador corporativo | Empresa, órgão público | Compra por CNPJ, faturamento a prazo, NF-e |
| Operador da loja | Equipe Aeria | Cadastro, estoque, pedidos, devoluções, atendimento |

Um detalhe estrutural: **a conta é única e os perfis são acumuláveis**. `Usuario` guarda o login; `PerfilCliente` e `PerfilAdministrativo` são opcionais e independentes. Um funcionário da Aeria pode também ser cliente, e escolhe com qual perfil entrar no momento do login. A escolha fica registrada na sessão.

## 4. Escopo funcional

### 4.1 Catálogo

Produto se divide em **Drone** e **Acessório**, com atributos próprios de cada tipo. As especificações técnicas são **colunas fixas e tipadas** na entidade, não atributo dinâmico (ver D14): em `Drone` são peso, dimensões dobrado/aberto, autonomia, alcance, velocidade máxima, resolução de foto, sensor, resolução de vídeo, estabilização, tipo e capacidade de bateria, tempo de carregamento, GPS, anticolisão, exigência e classe ANAC, registro SISANT. Spec nova é migration, e o preço disso é assumido conscientemente. Todo produto pertence a uma marca, uma subcategoria (que pertence a uma categoria) e um fornecedor. **Tipo e categoria não guardam a mesma informação** (D39): o tipo (Drone ou Acessório) diz o que o produto é e quais campos ele tem; a categoria só organiza a vitrine **dentro** de um tipo ("Profissionais" e "Lazer e criação" são categorias de drone; "Peças e energia" é de acessório). Por isso não existem as categorias "Drones" e "Acessórios": essa separação é o tipo. A compatibilidade entre acessório e produto é **relação N:N**, não texto descritivo (ver D17): é ela que alimenta a lista de acessórios compatíveis na página do drone e a sugestão do carrinho.

A **unidade de venda é o produto** (D40): cada versão é um produto próprio, com SKU, preço, custo, estoque e ficha técnica. "Falcon X2 Pro", "Falcon X2 Standard" e "Falcon X2 Pro Fly More" são três produtos. Isso existe porque uma versão pode esgotar enquanto outra continua disponível, e porque versões diferentes têm specs diferentes (câmera, autonomia, peso), que só cabem no produto.

Produtos parecidos se juntam num **grupo** (`GrupoProduto`), que vira uma página de venda só: a página de qualquer versão mostra o seletor "Versão" com as outras do grupo, e cada versão tem a própria URL. Na vitrine o grupo aparece como um card, "a partir de" o menor preço ativo; a busca devolve as versões. Produto sem grupo tem a própria página, como sempre. O nome curto da versão dentro do grupo fica em `rotuloNoGrupo` ("Pro", "S", "Fly More").

O produto também guarda **peso e dimensões da embalagem**, que são a base da cotação de frete. Isso é distinto do `pesoGramas` do drone, que é spec de exibição e filtro. Ver D16.

O produto tem três estados de publicação (rascunho, ativo, inativo), não um booleano, para permitir o rascunho salvo automaticamente que a tela de cadastro já prevê.

Garantia é definida **por produto** em meses, com o prazo de `ConfiguracaoLoja` servindo apenas de valor padrão no cadastro (D15).

**Kit e combo são um produto sem estoque próprio** (tipo `KIT`, D7 e D40). O `Kit` não guarda `estoqueFisico`: ele reúne outros produtos como componentes, cada um com a quantidade exigida (ex.: "Falcon X2 Pro Fly More" = 1 Falcon X2 Pro + 2 baterias). Vender o kit dá baixa no estoque de cada componente, nunca num contador próprio do kit: do contrário, vender a bateria avulsa e dentro do kit no mesmo dia contaria dois estoques que na verdade são a mesma peça física. A disponibilidade do kit é sempre derivada: o mínimo entre os componentes disponíveis, dividido pela quantidade que cada um exige. Componente nunca é outro kit.

Preço promocional não é campo do produto: é uma **Promoção com vigência** (início e fim), que pode ter escopo de produto, de carrinho (desconto acima de um valor) ou de frete.

Requisitos:
- Busca e filtros por marca, categoria, faixa de preço e atributos técnicos.
- Comparação entre modelos.
- Galeria de imagens, vídeo e manual em PDF.
- URL amigável por slug, com meta title e description.
- Registro de termos buscados, com destaque para os que retornam zero resultados.

### 4.2 Estoque

Estoque físico fica no produto (no kit, nos componentes). O disponível para venda é o físico menos as **reservas ativas**.

- Ao entrar no checkout, cria-se reserva com prazo de expiração.
- Pagamento aprovado converte a reserva em saída; expiração devolve o saldo.
- Toda alteração gera **movimento** (entrada, saída, ajuste, devolução, perda) com saldo resultante e **origem** (`MANUAL`, `SISTEMA`, `INTEGRACAO`). O autor só é preenchido quando a origem é manual: baixa por pagamento aprovado vem de webhook e expiração de reserva vem de job, nenhuma das duas tem pessoa responsável (ver D11).
- Itens serializados (drones) têm **unidade individual** com número de série, status, registro ANAC e validade de garantia. A unidade aponta para o item do pedido na expedição, e **um item com quantidade N recebe N unidades** (ver D10).

### 4.3 Compra

- Carrinho **funciona sem login**, identificado por token de sessão, e é vinculado ao cliente quando ele se autentica.
- Carrinho tem estado (ativo, abandonado, convertido, expirado) para permitir recuperação por e-mail.
- Item de carrinho e item de pedido referenciam o **produto** (a versão escolhida): é ele que tem preço e estoque, kit incluso como uma linha só.
- Cupom com validade, valor mínimo, limite total e limite por cliente, restrição por produto/categoria/marca.
- O cupom aplicado fica guardado no **carrinho** enquanto o cliente não fecha a compra. O **uso só se materializa quando o pedido é criado**: `UsoCupom` aponta para o pedido, de modo que cancelamento ou recusa de pagamento liberam o limite de volta ao cliente (ver D9).
- Todo desconto aplicado no pedido fica discriminado por origem (cupom ou promoção, com valor de cada um), dando procedência ao total em `Pedido.valorDesconto`.
- Lista de desejos.
- Checkout: endereço, modalidade de entrega, pagamento, revisão e confirmação.

### 4.4 Pagamento

O checkout pelo Asaas aceita Pix e cartão de crédito à vista ou parcelado. Boleto fica fora do escopo da integração atual. O faturamento PJ está sujeito a análise de crédito.

O projeto usa permanentemente o **sandbox do Asaas**, com cobranças de teste e sem movimentação de dinheiro real (D2, D61).

Um pedido tem **um ou mais pagamentos**. Após uma recusa, o cliente pode tentar novamente. Cada tentativa é um registro, com o vigente marcado. Estorno parcial de devolução também se registra aqui. O cliente pode salvar cartões. Os dados guardados são o token do Asaas, a bandeira, os quatro últimos dígitos e a validade (RN11).

### 4.5 Pedido, entrega e fiscal

- Estados: pendente, pago, separação, enviado, entregue, em devolução, devolvido, cancelado.
- Cada transição fica em histórico, com **origem** (`MANUAL`, `SISTEMA`, `INTEGRACAO`), observação e, quando manual, o autor. Transições disparadas por webhook do gateway ou por evento de rastreio não têm pessoa responsável (ver D11).
- O **endereço de entrega é congelado no pedido**, como o preço e o frete: editar ou excluir o endereço do cliente depois não altera pedidos já feitos (ver D12).
- Frete calculado em modelo **híbrido**: para as modalidades expressa e padrão, cotação em tempo real via integração com agregador de transportadoras (fora do domínio modelado, chamada externa); `RegraFrete` (tabela própria) cobre a retirada no showroom (custo fixo, normalmente zero) e serve de fallback quando a integração cai. `Entrega` guarda `origemCalculo`, `transportadora` e `codigoServicoTransportadora` além do custo/prazo já congelados como fotografia do momento.
- Modalidades: expressa, padrão e retirada no showroom.
- Rastreio com eventos.
- **NF-e simulada**, projeto de testes, sem emissão fiscal real. `emitir()` gera número, série e chave de acesso fictícios localmente; não há certificado digital A1, credenciamento na SEFAZ nem emissor terceirizado (Focus NFe, NFe.io). `xmlUrl`/`danfeUrl` apontam para um arquivo gerado localmente, não um documento fiscal válido.

### 4.6 Devolução e troca

Fluxo próprio, com protocolo: solicitação com motivo, análise interna, aprovação ou recusa, postagem reversa, recebimento, reembolso, conclusão. Resolução pode ser reembolso, troca ou reparo. A devolução pode gerar nota fiscal própria.

Política (ver D8): 7 dias corridos de arrependimento com frete reverso por conta da Aeria; 90 dias para vício em durável; lacre rompido aceito; análise em até 5 dias úteis após o recebimento; reembolso no método de pagamento original.

### 4.7 Atendimento

Chamado aberto pelo cliente (com ou sem pedido vinculado), com assunto, protocolo, histórico de mensagens e atendente responsável.

### 4.8 Notificações

Canal desta versão: **e-mail**, com **envio real** (diferente de pagamento e nota fiscal, que são simulados neste projeto; aqui o e-mail de fato chega). Provedor: **Resend**, plano gratuito. Modelo preparado para outros canais sem mudança estrutural.

- Textos em **template editável pelo administrador**, com variáveis, versionado, não hardcoded.
- Notificação guarda o texto já renderizado, como histórico do que foi enviado.
- Estado acompanha o ciclo real: enviada ao provedor, entregue, aberta, bounce, spam, falha, casados por identificador do provedor.
- Separação entre transacional (o cliente sempre recebe) e marketing (exige opt-in e link de descadastro).
- Preferência por tipo de notificação.

### 4.9 Administração e auditoria

- Papéis: admin, operador, catálogo, atendimento, somente leitura.
- Permissão por módulo (ver, editar, excluir), herdada do papel e ajustável por usuário.
- 2FA opcional por perfil.
- Log de auditoria: entidade, ação, campo, valor anterior e novo, autor, IP, data.
- Configuração da loja: dados fiscais, CEP de origem do frete, remetente padrão, prazos de arrependimento e garantia.

### 4.10 Conta e privacidade

Verificação de e-mail, recuperação de senha por token (só se aplica a quem tem senha local), sessões revogáveis, consentimento LGPD datado e versionado, e exclusão/anonimização de conta.

**Login social com Google**, além do login local por e-mail e senha. Uma conta (`Usuario`) pode ter um ou mais provedores vinculados: quem entra só via Google pode nunca definir senha; quem já tem conta local pode vincular o Google depois. O identificador usado é o `sub` do Google (estável), não o e-mail, que pode mudar de lado a lado.

## 5. Requisitos funcionais

| # | Área | Requisito |
|---|---|---|
| RF01 | Catálogo | Cadastrar produtos do tipo Drone e Acessório, cada um com atributos técnicos próprios. |
| RF02 | Catálogo | Todo produto pertence a uma marca, uma subcategoria e um fornecedor. Categoria e subcategoria são entidades separadas: cada subcategoria pertence a uma categoria, sem categoria pai. Toda categoria pertence a um tipo de produto, e o produto só entra em subcategoria de categoria do seu tipo (D39). |
| RF03 | Catálogo | Cada produto é uma unidade de venda, com SKU, preço de venda, custo, estoque e dimensões de embalagem próprios. Produtos parecidos se juntam num grupo, que vira uma página de venda com seletor de versão (D40). |
| RF04 | Catálogo | Kit é um tipo de produto composto por outros produtos com quantidade definida, sem estoque próprio (D40). |
| RF05 | Catálogo | Cadastrar promoções com vigência (início/fim) e escopo de produto, carrinho ou frete. |
| RF06 | Catálogo | Buscar e filtrar produtos por marca, categoria, faixa de preço e atributos técnicos. |
| RF07 | Catálogo | Comparar especificações entre dois ou mais modelos. |
| RF08 | Catálogo | Produto suporta galeria de imagens, vídeo e manual em PDF. |
| RF09 | Catálogo | Produto tem URL amigável (slug) e campos de SEO (meta title/description). |
| RF10 | Catálogo | Registrar termos buscados, sinalizando os que não retornaram resultado. |
| RF11 | Estoque | Controlar estoque físico e mínimo por produto; o kit não tem estoque próprio. |
| RF12 | Estoque | Criar reserva de estoque com prazo de expiração ao iniciar o checkout. |
| RF13 | Estoque | Pagamento aprovado confirma a reserva como saída definitiva; expiração da reserva devolve o saldo. |
| RF14 | Estoque | Toda alteração de estoque gera um movimento (entrada, saída, ajuste, devolução, perda), com saldo resultante e origem (manual, sistema ou integração); autor só quando manual. |
| RF15 | Estoque | Drone vendido tem unidade individual rastreada por número de série, vinculada ao item do pedido na expedição; um item com quantidade N recebe N unidades distintas. |
| RF16 | Compra | Manter carrinho sem login, identificado por token de sessão. |
| RF17 | Compra | Vincular carrinho anônimo ao cliente automaticamente quando ele se autentica. |
| RF18 | Compra | Marcar e permitir notificar carrinhos abandonados. |
| RF19 | Compra | Manter lista de desejos independente do carrinho. |
| RF20 | Compra | Aplicar cupom de desconto no carrinho, respeitando validade, valor mínimo e limites de uso; o cupom aplicado fica guardado no carrinho até o fechamento. |
| RF21 | Compra | Checkout coleta endereço de entrega, modalidade de entrega e forma de pagamento antes da confirmação. |
| RF22 | Pagamento | Aceitar PIX, cartão, boleto e faturamento PJ como métodos de pagamento. |
| RF23 | Pagamento | Pedido pode ter mais de um registro de pagamento (novas tentativas após recusa), com um marcado como vigente. |
| RF24 | Pagamento | Cliente pode salvar cartões, armazenando apenas token do gateway e dígitos mascarados. |
| RF25 | Pagamento | Sistema permite estorno total ou parcial de um pagamento. |
| RF26 | Pedido/Entrega | Pedido percorre estados definidos, com histórico de transições registrando origem e, quando manual, autor. |
| RF27 | Pedido/Entrega | Frete calculado via integração com agregador de transportadoras para expressa/padrão, com tabela própria como fallback e para retirada no showroom. |
| RF28 | Pedido/Entrega | Entrega registra transportadora, código de rastreio e eventos de rastreio. |
| RF29 | Fiscal | Emitir nota fiscal (simulada) vinculada ao pedido. |
| RF30 | Devolução | Cliente solicita devolução ou troca de um pedido, informando motivo. |
| RF31 | Devolução | Solicitação percorre análise, aprovação/recusa, postagem reversa, recebimento e conclusão. |
| RF32 | Devolução | Aplicar a política de devolução configurada (prazo de arrependimento, aceite de lacre rompido, prazo de análise, método de reembolso). |
| RF33 | Atendimento | Cliente abre chamado de suporte, associado ou não a um pedido. |
| RF34 | Atendimento | Atendente responde e encerra um chamado, com histórico de mensagens preservado. |
| RF35 | Avaliações | Cliente avalia produtos que comprou; avaliação é marcada como compra verificada automaticamente. |
| RF36 | Avaliações | Avaliações e perguntas passam por moderação (pendente/aprovada/rejeitada) antes de publicação. |
| RF37 | Avaliações | Cliente pergunta sobre um produto; loja ou outros clientes podem responder. |
| RF38 | Notificações | Enviar e-mails transacionais reais (confirmação de pedido, pagamento aprovado, envio, rastreio, devolução, resposta de chamado). |
| RF39 | Notificações | Textos de e-mail são editáveis pelo administrador via template com variáveis, sem necessidade de novo deploy. |
| RF40 | Notificações | Registrar o resultado real de entrega do e-mail (entregue, aberto, bounce, spam) via webhook do provedor. |
| RF41 | Notificações | Cliente configura preferência de recebimento por tipo de notificação; e-mail de marketing inclui link de descadastro. |
| RF42 | Administração | Cadastrar usuários administrativos com papel (admin, operador, catálogo, atendimento, somente leitura). |
| RF43 | Administração | Permissões de módulo (ver, editar, excluir) são herdadas do papel e ajustáveis por usuário. |
| RF44 | Administração | Administrador pode habilitar 2FA na própria conta. |
| RF45 | Administração | Registrar log de auditoria para ações administrativas sensíveis, com autor, campo alterado e valores anterior/novo. |
| RF46 | Administração | Manter configuração única da loja (dados fiscais, CEP de origem, prazos de garantia e devolução). |
| RF47 | Conta | Usuário se autentica por e-mail/senha ou por login social com Google. |
| RF48 | Conta | Uma conta tem perfil de cliente e perfil administrativo simultaneamente, escolhendo qual usar no login. |
| RF49 | Conta | Oferecer verificação de e-mail e recuperação de senha por token, quando aplicável. |
| RF50 | Conta | Cliente pode revogar sessões ativas da própria conta. |
| RF51 | Conta | Registrar consentimento LGPD datado e versionado; permitir exclusão/anonimização da conta mediante solicitação. |
| RF52 | Compra | Registrar o uso de cupom vinculado ao pedido; cancelamento do pedido devolve o uso ao limite do cliente. |
| RF53 | Pedido/Entrega | Discriminar cada desconto do pedido por origem (cupom ou promoção) e valor. |
| RF54 | Pedido/Entrega | Congelar o endereço de entrega no pedido no momento da compra. |
| RF55 | Catálogo | Produto tem três estados de publicação: rascunho, ativo e inativo. |
| RF56 | Catálogo | Garantia é definida em meses por produto, herdando o padrão da configuração da loja. |
| RF57 | Pedido/Entrega | Cotação de frete usa peso e dimensões da embalagem do produto; no kit, derivados dos componentes salvo sobrescrita manual. |

## 6. Regras de negócio

| # | Regra |
|---|---|
| RN01 | Não se vende acima do estoque disponível (físico menos reservas ativas). |
| RN02 | Reserva não confirmada expira e devolve o saldo. |
| RN03 | Cupom exige validade vigente, valor mínimo atingido e limites de uso não excedidos. |
| RN04 | Avaliação só é "compra verificada" se houver item de pedido de origem. |
| RN05 | Avaliação e pergunta passam por moderação antes de publicar. |
| RN06 | Preço do item é congelado no pedido; alteração posterior no catálogo não afeta pedidos existentes. |
| RN07 | Custo e prazo de frete são congelados no pedido. |
| RN08 | Toda transição de status de pedido gera histórico com origem registrada (manual, sistema ou integração); o autor é obrigatório quando a origem é manual e nulo nos demais casos. |
| RN09 | Devolução só é aceita dentro do prazo de arrependimento configurado. |
| RN10 | Marketing exige opt-in e link de descadastro; transacional não. |
| RN11 | O backend recebe o número completo e o CVV em trânsito, repassa ao Asaas e descarta. É proibido armazenar esses dados ou registrar em log o corpo das requisições de pagamento e de cadastro de cartão. Para cartões salvos, os dados guardados são o token do Asaas, a bandeira, os quatro últimos dígitos e a validade. |
| RN12 | Drone entregue tem número de série vinculado ao item do pedido. |
| RN13 | Uso de cupom só se materializa com a criação do pedido; pedido cancelado ou não pago libera o uso de volta ao limite do cliente. |
| RN14 | Item de pedido com quantidade N de produto serializado recebe N unidades individuais distintas. |
| RN15 | Endereço de entrega é congelado no pedido; alteração posterior no cadastro do cliente não afeta pedidos existentes. |
| RN16 | Todo valor em `Pedido.valorDesconto` tem procedência registrada em pelo menos um desconto de origem cupom ou promoção. |
| RN17 | Produto em rascunho não aparece no storefront nem pode ser adicionado ao carrinho. |
| RN18 | Produto sem peso e dimensões de embalagem não pode ser publicada, porque inviabiliza a cotação de frete. |

## 7. Requisitos não-funcionais

| # | Categoria | Requisito |
|---|---|---|
| RNF01 | Arquitetura | API Quarkus/Java seguindo o padrão do projeto de referência: `DefaultEntity` como `@MappedSuperclass` com id `Long` e auditoria automática; enums de domínio com id e nome, conversor JPA e endpoint de leitura para popular selects; DTO de entrada `XxxRequestDTO` e de saída `XxxResponseDTO`, ambos `record`, com Bean Validation na entrada e mapper entre entidade e DTO; referência a outra entidade no corpo como `idXxx` e na resposta aninhada; `PanacheRepository`; service com transação e validação própria; paginação por `page`/`pageSize` com resposta `PageResponse`; erros no formato Problem (400, 404, 409, 503). Ver D31. |
| RNF02 | Segurança | Senha com hash forte quando existir (contas só-Google não têm); OAuth 2.0/OIDC para login com Google; tokens de sessão e de recuperação expiráveis; 2FA opcional no admin; dado de cartão nunca armazenado, só token do gateway e dígitos mascarados. |
| RNF03 | Privacidade (LGPD) | Consentimento registrado e versionado por tipo; dados pessoais fora de log; exclusão/anonimização de conta sob solicitação. |
| RNF04 | Desempenho | Listagem de catálogo paginada; busca com índice; sem meta numérica de latência definida neste estágio (projeto de testes, sem carga real a validar). |
| RNF05 | Disponibilidade | Sem SLA formal (projeto de testes, não operação real); indisponibilidade de uma integração externa (frete, e-mail) não deve travar o restante do fluxo de compra. |
| RNF06 | Escalabilidade | Fora de escopo deste projeto (ver Não-objetivos); o modelo (estoque por produto, DTO/Repository isolados por módulo) não impede evolução futura, mas não há meta de volume a suportar. |
| RNF07 | Usabilidade | Interface responsiva: toda tela (storefront e admin) funciona no navegador do desktop e no navegador de celular (largura de 360 a 480px), ver D20. Navegação e rótulos em português. |
| RNF08 | Acessibilidade | Boas práticas básicas (contraste, navegação por teclado, texto alternativo em imagem); sem certificação formal WCAG neste projeto. |
| RNF09 | Compatibilidade | Navegadores modernos (Chrome, Firefox, Edge, Safari) nas duas últimas versões; sem suporte a navegadores legados. |
| RNF10 | Observabilidade | Log estruturado de erros e das chamadas a integrações externas (gateway de pagamento, agregador de frete, provedor de e-mail); falha de integração externa é distinguível de erro interno no log. |
| RNF11 | Auditoria | Ações administrativas sensíveis (criação, atualização, exclusão, login, mudança de status) geram log com autor, campo alterado, valor anterior e novo, IP e data. |
| RNF12 | Manutenibilidade | Estrutura de código replica o padrão do projeto de referência (SGA) em todos os módulos, para reduzir divergência entre partes escritas em momentos diferentes; diagramas de classes (`.puml`) versionados junto do código. |
| RNF13 | Internacionalização | Só português (pt-BR) e Real (BRL) nesta versão; sem suporte a multi-idioma ou multi-moeda. |
| RNF14 | Ambiente | Projeto de testes/estudo: pagamento em sandbox e nota fiscal simulada, sem dinheiro real nem emissão fiscal válida; e-mail é a única integração que sai para o mundo real (ver D2, D3, D5). |
| RNF15 | Conformidade legal | Política de devolução segue o piso do CDC (arrependimento e vício em durável, ver D8); consentimento e exclusão seguem a LGPD; não há garantia de conformidade fiscal real, dado que a NF-e é simulada. |

## 8. Métricas

| Métrica | Por que importa |
|---|---|
| Taxa de conversão | Saúde geral da loja |
| Abandono de carrinho e recuperação | Retorno direto do fluxo de e-mail |
| Buscas sem resultado | Lacuna de catálogo |
| Recusa de pagamento por método | Problema de gateway ou de UX no checkout |
| Prazo médio de entrega vs. prometido | Confiabilidade da regra de frete |
| Taxa de devolução por motivo | Qualidade de produto ou de descrição |
| Entrega e abertura de e-mail | Saúde do canal de notificação |

## 9. Faseamento

O painel administrativo vem primeiro (D19): a loja só tem o que vender e o que mostrar depois que catálogo, estoque, promoções e cupons podem ser cadastrados pela operação. Marca, categoria, subcategoria e fornecedor já estão entregues. O backlog detalhado fica nas issues do GitHub, uma por tarefa, agrupadas em milestones por fase.

| Fase | Entrega |
|---|---|
| 1 | **Painel administrativo**: login do admin, usuários com papéis e permissões, configuração da loja, catálogo completo (produto, drone, acessório, kit, grupo de produtos, compatibilidade, mídia), movimento de estoque, promoções, cadastro de cupons, pedidos (listagem, detalhe e mudança de status) e dashboard |
| 2 | **Conta do cliente e vitrine**: perfil e endereços do cliente, sessão com perfil ativo, listagem, filtros e página de produto, lista de desejos |
| 3 | **Compra, pagamento e entrega**: reserva de estoque, carrinho anônimo, aplicação de cupom, checkout, pagamento, cartões salvos, frete, rastreio, notificações transacionais, verificação de e-mail |
| 4 | **Pós-venda**: devolução, estorno, nota fiscal, número de série, atendimento, avaliações e perguntas |
| 5 | **Auditoria, marketing e busca**: log de auditoria, preferências de notificação e marketing, termos buscados, comparação, 2FA, LGPD, login com Google |

## 10. Decisões registradas

| # | Decisão |
|---|---|
| D1 | Login por e-mail e senha, não por CPF/CNPJ. Documento fica no `PerfilCliente`, pedido no cadastro/checkout. Aplicado: o formulário de entrada de `login.html` usa e-mail e senha, e o documento é pedido apenas na aba de criação de conta. |
| D2 | Pagamento permanentemente no **sandbox do Asaas**, sem movimentação de dinheiro real (D61). |
| D3 | *(Substituída pela D58.)* NF-e **simulada**, sem certificado digital, sem SEFAZ, sem emissor terceirizado. `emitir()` gera identificadores fictícios localmente. |
| D4 | Frete em modelo **híbrido**: cotação em tempo real via agregador de transportadoras para expressa/padrão; tabela própria (`RegraFrete`) só para retirada no showroom e como fallback se a integração cair. |
| D5 | *(Substituída pelas D57 e D58.)* E-mail com **envio real** via **Resend** (plano gratuito), diferente de pagamento e NF-e, que ficam simulados. |
| D6 | **Login social com Google**, além de e-mail/senha local. Conta única (`Usuario`) pode ter várias `ContaSocial` vinculadas. |
| D7 | **Kits e combos** sem estoque próprio, compostos por `ComponenteKit` (outros produtos + quantidade). Estoque e baixa acontecem sempre no componente. Desde a D40, o kit é o tipo de produto `Kit`, não mais uma variante. |
| D8 | **Política de devolução**: 7 dias corridos de arrependimento (piso do CDC), frete de volta por conta da Aeria; 90 dias para vício em produto durável, com escolha entre troca/reparo/reembolso; lacre rompido não invalida o arrependimento (produto se testa ligando), desde que completo e sem dano; 5 dias úteis de prazo de análise após o recebimento; reembolso no mesmo método de pagamento usado na compra. Parâmetros em `ConfiguracaoLoja`. |
| D9 | **Cupom vinculado ao pedido**: `Carrinho` guarda o cupom aplicado; `UsoCupom` aponta para `Pedido`. Uso só conta quando vira pedido, e cancelamento libera o limite. Desconto do pedido discriminado por origem em `DescontoPedido`. |
| D10 | **Unidade serializada por item**: relação invertida para `UnidadeIndividual → ItemPedido` com cardinalidade `0..*`, permitindo N séries numa linha com quantidade N. |
| D11 | **Origem de registro**: `MovimentoEstoque`, `HistoricoStatusPedido` e `HistoricoDevolucao` ganham `origem: OrigemRegistro` (`MANUAL`, `SISTEMA`, `INTEGRACAO`) e `autor` passa a `0..1`, preenchido só quando manual. Evita usuário-fantasma na base e distingue ação humana de job e de webhook. |
| D12 | **Endereço congelado**: `EnderecoPedido` como fotografia no pedido, com referência opcional ao `Endereco` de origem apenas para rastreio de procedência. |
| D13 | **Substituída pela D40.** Previa a tabela de variantes embutida no cadastro do produto; preço, SKU, custo, estoque e embalagem voltam a ser campos do produto. |
| D14 | **Specs técnicas como colunas fixas** e tipadas em `Drone`, não atributo dinâmico. Ganha filtro por faixa, validação e comparação diretos; perde a capacidade de o admin criar spec nova sem deploy. Aceito por ser projeto de estudo. |
| D15 | **Garantia por produto** em meses; `ConfiguracaoLoja.prazoGarantiaDias` vira apenas o valor padrão sugerido no cadastro. |
| D16 | **Peso e dimensão desdobrados**: `Drone.pesoGramas` e `dimensoesDobrado`/`dimensoesAberto` são spec de exibição e filtro; `Produto.pesoEmbalagemKg` e as três dimensões da caixa são o que cota frete. No kit, derivados da soma dos componentes com sobrescrita opcional. |
| D17 | **Compatibilidade como relação N:N** entre `Acessorio` e `Produto`, substituindo o campo texto `Acessorio.compatibilidade`. Como `Acessorio` herda de `Produto`, o mesmo vínculo cobre acessório-drone (bateria e modelo) e acessório-acessório (carregador e bateria). O vínculo é recíproco: aparece nos dois cadastros e habilita filtro real, em vez de depender de nome digitado sem erro. Fecha a pendência P1. |
| D18 | **Contato do fornecedor em três colunas**: `Fornecedor.contato` vira `nomeContato`, `emailContato` e `telefoneContato`. Permite busca por e-mail ou telefone e validação de formato, que a string única não permitia. |
| D19 | **Painel administrativo primeiro.** A fase 1 entrega todas as telas do admin integradas à API antes do storefront. Pedidos entram no admin já na fase 1, alimentados por carga de dados, e passam a ser criados pelo checkout na fase 3. |
| D20 | **Web responsiva, sem app nativo.** Toda tela é entregue para o navegador do desktop e para o navegador do celular (360 a 480px). O desenho continua desktop-first, mas a tela só é dada como pronta depois de conferida nas duas larguras; não há aplicativo nativo. |
| D21 | **Rascunho aceita campos vazios.** Marca e categoria em `RASCUNHO` salvam sem nenhum campo preenchido; os obrigatórios só valem para `ATIVA`/`INATIVA`. A API trata texto em branco como não informado. |
| D22 | **Registro inexistente responde 404** (formato Problem) em consulta, alteração e exclusão, como no projeto de referência SGA. |
| D23 | **Busca por nome não diferencia maiúsculas** em marca, categoria e fornecedor. Ignorar acentos fica para a busca do catálogo (#43); o filtro de produto já ignora. |
| D24 | **O que está em uso não se exclui, se inativa.** Excluir marca, subcategoria ou fornecedor com produtos, ou categoria com subcategorias, responde 409 com a contagem e a orientação de inativar. Não há exclusão em cascata. |
| D25 | **Autenticação nos testes.** A carga de dados (`import.sql`) da #4 cria o administrador `admin@aeria.com.br` (senha `aeria123`, papel `ADMIN`). Os testes chamam a API pelo apoio `testes/Api.java`, que entra com esse usuário e manda o token em toda requisição; enquanto `/auth/login` não existir, manda sem token. Assim a #4 protege as rotas sem quebrar os testes já entregues. |
| D26 | **Preço de venda no item de venda.** Era `VarianteProduto.preco`; desde a D40 é `Produto.preco`, o preço cheio de venda. Fecha a pendência P2: margem exibida = (preço - custo) / preço, em %, calculada no backend e devolvida como `margemPercentual`. |
| D27 | **Drone e acessório em rotas próprias.** Herança JPA `JOINED`. Cadastro e alteração em `/drones` e `/acessorios`; `/produtos` fica só para listar, consultar, excluir e filtrar todos os tipos, com `tipo: {id, nome}` (`DRONE`, `ACESSORIO`) na resposta. Os testes `base` de produto passam para a etiqueta `issue-8` no PR da #8. |
| D28 | **Rascunho e exclusão valem para todo cadastro do admin.** D21 (rascunho aceita campos vazios) vale também para produto, drone e acessório: só o tipo é obrigatório. D24 (em uso não se exclui) vale para todo cadastro: produto com pedido ou reserva, cupom já usado e promoção já aplicada em pedido respondem 409 e devem ser inativados. |
| D29 | **Mídia por arquivo, vídeo por link.** Imagem e manual PDF sobem por upload (`multipart/form-data`) e são servidos em `/midias/arquivos/{nome}`; vídeo é só a URL. `MidiaProduto.url` guarda o endereço público nos três casos. Onde o arquivo fica, tipos e tamanhos: D42. |
| D30 | **Conflito de estado responde 409.** Transição de status inválida (pedido, devolução, chamado, moderação) responde 409 no formato Problem (`/errors/conflict`), não 422. A API não usa 422. |
| D31 | **Todo enum de domínio segue o padrão de status.** Banco guarda o id; a API recebe `idXxx` e devolve `{id, nome}`; os valores ficam numa rota de leitura `/<enum-em-kebab-case>` (ex.: `/tipos-movimento`, `/papeis-administrativos`). Ids começam em 1, na ordem do diagrama. |
| D32 | **Endereço do cliente reaproveita o módulo `endereco`.** `Endereco` do cliente tem `apelido`, `cep`, `logradouro`, `numero`, `complemento`, `bairro`, `municipio` (via `idMunicipio`, como o fornecedor) e `principal`. `EnderecoPedido` congela cidade e UF como texto, porque é fotografia. |
| D33 | **Rotinas agendadas também rodam sob demanda.** Expirar reservas e marcar carrinho abandonado rodam com `@Scheduled` e também por `POST /admin/rotinas/{nome}` (só `ADMIN`), o que serve à operação e aos testes. Prazos em `aeria.reserva.minutos` e `aeria.carrinho.abandono-horas`. |
| D34 | **Integrações externas falsas nos testes.** Como o ViaCEP, Asaas, agregador de frete e Resend têm um REST Client com URL configurável. No `%test`, cada URL aponta para o falso correspondente em `src/test` (`AsaasFalso`, `FreteFalso`, `ResendFalso`). Nenhum teste depende da internet. |
| D35 | **Usuário administrativo.** `Usuario` ganha `nome`. O admin cria o usuário com nome, e-mail, papel, senha provisória e permissões; o convite por e-mail entra com a #33. Telefone, equipe, observações, foto, o status "Suspenso" e a caixa "Exigir 2FA" saem do protótipo: o 2FA é ligado pelo próprio usuário (RF44, #45). Exceção à D28: usuário é ATIVO ou INATIVO e não tem rascunho; o cadastro só tem "Cancelar" e "Criar usuário" (#83). |
| D36 | **O modelo vence o protótipo.** "Categoria pai" sai das telas de categoria (RF02); "Inscrição estadual", "Observações internas" e "Disponível para vincular" saem do cadastro de fornecedor. As rotas que as telas pedem e não tinham issue viram duas issues novas: "Ações em lote, reordenação de categorias, exportação CSV e etiqueta de pedido" e "Proposta comercial para empresas" (`docs/issues/`). |
| D37 | **Login com Google por ID token.** O front usa o botão do Google Identity Services e manda o ID token para `POST /auth/google`; o backend valida no endpoint `tokeninfo` do Google e usa o `sub` como identificador (D6). Não há redirecionamento OAuth pelo backend. |
| D38 | **O protótipo é a referência das telas.** Cada tela do Angular é testada contra a tela correspondente do protótipo publicado (`frontend/e2e`, Playwright): estrutura, tokens e estilo, e ausência de rolagem horizontal no celular. Mudança de design começa por um PR no protótipo; só depois a tela real muda. As telas que já seguem o protótipo ficam em `frontend/e2e/telas-entregues.txt` e bloqueiam o merge. |
| D39 | **Tipo e categoria têm papéis diferentes.** O tipo (`DRONE`, `ACESSORIO`) é o único que separa drone de acessório: define os campos (D14), a tabela (D27) e as rotas. A categoria organiza a vitrine dentro de um tipo: `Categoria` ganha `tipo` (obrigatório fora do rascunho), drone só entra em subcategoria de categoria de drone e acessório só em de acessório (400 em `idSubcategoria`), e categoria ou subcategoria com produtos não muda de tipo (409). As páginas "Drones" e "Acessórios" da loja filtram por tipo, não por categoria. Evita guardar a mesma informação em dois lugares sem nada que as mantenha iguais. |
| D40 | **Cada versão é um produto; o grupo junta as versões numa página.** Sai `VarianteProduto`: SKU (no lugar de `modelo`), preço, custo, estoque físico e mínimo e embalagem passam para `Produto`. Entra `GrupoProduto` (nome, slug, descrição curta, ativo), com `Produto.grupo` opcional, `rotuloNoGrupo` (obrigatório com grupo e único dentro dele) e `ordemNoGrupo`. Kit vira o terceiro tipo da herança (`KIT`), com `ComponenteKit` apontando para `Produto`. Carrinho, lista de desejos, pedido, estoque (movimento, reserva, unidade), promoção e cupom passam a apontar para `Produto`. Na loja, o grupo é um card só ("a partir de" o menor preço ativo), a página da versão mostra as outras do grupo no seletor "Versão" e a avaliação é gravada por versão, com a média do grupo na página. Motivo: versões têm specs diferentes, que só cabem no produto, e quase todo produto tinha uma variante única "Padrão". Substitui D13 e ajusta D7, D16 e D26. |
| D41 | **O protótipo 02 (navbar e efeitos) é a referência.** Substitui o protótipo anterior em `docs/design/prototipo`, mantendo as mesmas 42 telas e o mesmo modelo. Entram: camada de efeitos (`spell`, `navbar-aceternity`, `admin-fx`), fotos de todos os produtos, página de produto por item (`produto.html?p=<slug>`), barra do admin flutuante com menus agrupados e conteúdo limitado a 1320px, faixa de promoção, mega menu, busca com sugestões e card de receita por categoria no dashboard. No sistema, os efeitos respeitam "reduzir movimento" (`DESIGN.md`, seção Movimento). Elementos que pedem dado novo (faixa de promoção, sugestões de busca, receita por categoria) entram por issue própria. |
| D42 | **Arquivos em armazenamento de objetos compatível com S3, rodando RustFS.** Alternativas pesquisadas em nov/2026: Amazon S3 (pago, exige conta e credenciais), RustFS (Apache 2.0, 1.0 estável desde set/2026, um container com console web), Garage (AGPL 3.0, leve, sem console e com API S3 mais restrita), SeaweedFS (Apache 2.0, sistema de arquivos distribuído com S3 por cima, mais do que o projeto precisa) e MinIO (repositório arquivado em 2026, descartado). Escolhido o RustFS no `compose.yaml`, acessado pela extensão `quarkus-amazon-s3` (SDK da AWS) com `endpoint-override` e `path-style-access`: trocar para a AWS é só configuração. Um bucket privado (`aeria-midias`); a API faz o meio de campo, então a URL pública continua `/midias/arquivos/{nome}`, com `?download=true` para baixar (`Content-Disposition: attachment`). Chave do objeto: `produtos/{idProduto}/{uuid}.{ext}`. Validação no front e no back: imagem PNG, JPEG ou WebP até 5 MB; manual PDF até 20 MB; extensão, content-type e assinatura do arquivo precisam bater. Exclusão: apagar a mídia remove o objeto; excluir a principal promove a próxima na ordem; a última imagem de um produto ativo não se exclui (409, inative o produto antes); excluir o produto remove todos os objetos dele; produto que não pode ser excluído (D28) mantém as mídias. Substitui a gravação em disco da D29. |
| D43 | **A casca da loja segue o protótipo 02 onde ele contradiz a #96.** Saem o indicador deslizante do menu, o brilho de selo e a faixa de marcas; da camada de efeitos, a navbar fica só com o mega menu de Drones. O mega menu usa o conteúdo fixo do protótipo até a `/loja/categorias` da #21, que passa a alimentá-lo. Aplica a D41 à casca entregue no PR #101. |
| D44 | **A barra do admin segue o protótipo 02 sem a pílula deslizante entre os grupos**, pelo mesmo motivo da D43. O número das "Ações rápidas" também sai, porque pede um dado que a API não tem. (PR #102) |
| D45 | **Os efeitos do admin desligam com "reduzir movimento"**, como manda o `DESIGN.md` para o sistema, embora o protótipo os religue. (PR #102) |
| D46 | **`imagemPrincipal` é calculada por `@Formula` em `Produto`**: uma subconsulta só de leitura, sem N+1. Na carga, cada produto tem o próprio arquivo de foto, para que excluir a mídia de um não apague a de outro. (PR #102) |
| D47 | **No upload, o content-type precisa bater com a extensão.** `application/octet-stream` também é aceito, e a assinatura do arquivo decide. Complementa a D42. (PR #102) |
| D48 | **O logo da marca vai para o mesmo bucket, com a chave `marcas/{idMarca}/{uuid}.{ext}`**, e é servido por `/midias/arquivos/{nome}`. O SVG sai com `Content-Security-Policy: sandbox`. (PR #102) |
| D49 | **`Pedido` guarda o `carrinho` de origem**, que o liga às reservas, **e o `metodoPagamento`** escolhido no checkout. (PR #103) |
| D50 | **O checkout aceita cartão de crédito novo ou salvo.** Quando o cliente escolhe salvar o cartão, o backend guarda o token devolvido pelo Asaas após a aprovação da cobrança. `POST /conta/cartoes` também permite tokenizar e salvar um cartão sem compra. A cobrança com cartão salvo usa o token sem pedir CVV (RN11, D61). |
| D51 | **Criar a conta é aceitar os termos e a política vigentes**: o front envia as versões de `GET /loja/termos`. A caixa de aceite entra no protótipo numa próxima rodada. (PR #103) |
| D52 | **O token temporário do 2FA é um identificador guardado no servidor por 5 minutos**, e não um JWT. (PR #103) |
| D53 | **A conta criada só com Google é PF, sem documento e sem senha.** O `documento` de `PerfilCliente` aceita nulo, o que também atende a anonimização da #46. (PR #103) |
| D54 | **A promoção de produto vira desconto no fechamento do pedido**, sem mudar o total que o carrinho mostra. (PR #103) |
| D55 | **O pagamento aprovado lança SAIDA no estoque mesmo que a reserva já tenha expirado.** (PR #103) |
| D56 | **Autenticação e autorização pelo Keycloak, intermediadas pelo Quarkus** (atividade da disciplina). Realm `aeria` com o client confidencial `aeria-api`, cujo segredo fica só no backend, e os papéis `CLIENTE`, `ADMINISTRATIVO` e `ADMIN`. O Angular nunca fala com o Keycloak: login, cadastro, renovação, logout e "quem sou eu" passam por `/auth/*` na API, que conversa com o Keycloak por OIDC (token endpoint, revogação e logout) e pela Admin API (cadastro, papéis, e-mail de verificação e de recuperação por `execute-actions-email`). Os endpoints usam `quarkus-oidc` como resource server, com `@RolesAllowed` e respostas 401 e 403 no formato Problem. No Angular, um interceptor anexa o token e renova quando ele expira, e guards controlam as rotas por autenticação e papel. Nenhuma senha fica no banco do e-commerce. O 2FA do admin é OTP do Keycloak, e a API repassa o código no login. Sai o login com Google (#47) e sai o login próprio: sessão e JWT da #20, 2FA próprio da #45 e tokens da #33. `PerfilCliente` e `UsuarioAdministrativo` ficam na API, ligados ao usuário do Keycloak pelo `sub`. (Davi, 21/11) |
| D57 | **E-mail pelo Gmail via SMTP, no lugar do Resend.** Uma conta Gmail com senha de app (verificação em duas etapas) envia tanto os e-mails do Keycloak (verificação de conta e "esqueci minha senha", configurados no `smtpServer` do realm) quanto os avisos da loja (pedido confirmado, pago, enviado). Credenciais só no `.env` (`AERIA_SMTP_*`). Substitui o Resend da D5. (Davi, 04/12) |
| D58 | **Integrações externas nos ambientes sandbox dos fornecedores.** O checkout da Aeria integra o Asaas conforme D61. O cliente escolhe método e parcelas na Aeria e vê o resultado do cartão ou o QR Code e o código copia e cola do Pix na própria loja. NF-e no **PlugNotas sandbox** (TecnoSpeed), sem exigir certificado digital. Frete e **etiqueta** no Melhor Envio sandbox, com o saldo fictício da conta e download da etiqueta em PDF no admin. Substitui a NF-e simulada da D3 e a parte sobre pagamento e NF-e simulados da D5. (Davi, 04/12) |
| D59 | **Mensageria com RabbitMQ para os efeitos depois do pagamento.** O pagamento aprovado publica `pedido.pago`; filas separadas consomem e enviam o e-mail, emitem a NF-e e geram a etiqueta, com nova tentativa quando o serviço externo falha. RabbitMQ no `compose.yaml`, acessado pela extensão de mensageria do Quarkus. Os eventos CDI internos que não falam com serviço externo continuam como estão. (Davi, 04/12, sugestão do professor) |
| D60 | **Produção cria e evolui o banco só por migrations Flyway.** No perfil `prod`, o Hibernate não gera schema: o Flyway aplica `db/migration` na subida (V1 schema, V2 localidades do IBGE, V3 administrador inicial). Toda mudança de entidade vem acompanhada de uma migration nova, sem editar as já aplicadas. Dev e testes continuam com `drop-and-create` e os `import*.sql`. (Davi, 06/12, PR #119) |
| D61 | **Asaas sandbox substitui o Mercado Pago nas decisões D2 e D58.** O checkout aceita Pix e crédito à vista ou parcelado. Débito e boleto ficam fora do escopo. O REST Client usa por padrão `https://api-sandbox.asaas.com/v3` (`AERIA_ASAAS_URL`), o header `access_token` (`AERIA_ASAAS_TOKEN`) e um `User-Agent`. No `%test`, aponta para `AsaasFalso` (D34). O backend repassa os dados de cartão ao Asaas em trânsito, conforme RN11, e usa `creditCardToken` para cartões salvos. O Pix pode ser confirmado pelo simulador no perfil `dev`. O webhook autentica com `asaas-access-token` (`AERIA_ASAAS_WEBHOOK_TOKEN`) e o backend consulta o gateway antes de aplicar o status. Falha 5xx ao criar cobrança retorna 502, sem reenvio automático de Pix ou cartão. (Davi, 09/12) |

## 11. Pendências em aberto

| # | Pendência |
|---|---|
| P3 | O painel administrativo foi revisado e completado (20 telas, todo CRUD com listagem e formulário). As 16 telas do storefront ainda não foram revisadas contra o modelo v1.3; o contrato de API de cada issue da fase 2 em diante fecha os campos de cada tela. |
