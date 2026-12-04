# Spec: botão de mostrar/ocultar senha

Pedido do Davi (04/12): "olhinho" para conferir a senha digitada.

## Requisitos
- R1. Componente standalone em `frontend/src/app/shared/components/` que envolve um `<input>` de senha (projeção de conteúdo) e acrescenta um botão de ícone de olho à direita, dentro do campo. Clicar alterna o `type` entre `password` e `text`.
- R2. Acessibilidade: `<button type="button">` (nunca envia o formulário), `aria-label` "Mostrar senha" / "Ocultar senha", `aria-pressed`, alcançável pelo teclado. O foco continua no input depois de alternar, sem perder o que foi digitado nem a posição do cursor.
- R3. Ícone: olho e olho riscado em SVG inline com `stroke="currentColor"`, no mesmo estilo dos ícones do projeto (ver o sprite em `layout/storefront/storefront-nav/storefront-nav.html`). Cor, tamanho e espaçamento só com os tokens do `DESIGN.md`; o input ganha padding à direita para o texto não passar por baixo do botão. Sem animação (se tiver, respeita `prefers-reduced-motion`).
- R4. Aplicar em todos os `type="password"` de: `storefront/auth/login/login.html` (login e cadastro: senha e confirmar senha), `storefront/conta/perfil/conta-perfil.html` e `admin/usuarios/cadastro/usuario-cadastro.html`. Nada mais nessas telas muda; `autocomplete`, `id`, `name`, `ngModel` e validações continuam.
- R5. `*.spec.ts` do componente: alterna o type, troca o `aria-label`/`aria-pressed`, botão é `type="button"`.
- R6. Funciona de 360 px ao desktop sem rolagem horizontal.

## Verificação
Só o spec do componente novo e os specs das três telas, se existirem; depois `npx ng build` uma vez. Use `VITEST_MAX_WORKERS=1` e `NG_BUILD_MAX_WORKERS=1` (pouca memória).
