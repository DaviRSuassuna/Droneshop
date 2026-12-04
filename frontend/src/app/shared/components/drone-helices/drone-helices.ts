import { Component, computed, input, signal } from '@angular/core';

/** Motor na foto: centro, raios do disco, inclinação e sentido do giro (1 horário, -1 anti). */
type Rotor = readonly [cx: number, cy: number, rx: number, ry: number, inclinacao: number, sentido: 1 | -1];

/** Posição dos motores nas fotos do protótipo (spell.js, função helices), em pixels da foto original. */
const MODELOS = {
  heron: {
    w: 1375,
    h: 700,
    rotores: [
      [405, 45, 245, 70, -13, 1],
      [1160, 130, 225, 80, 22, -1],
      [160, 275, 195, 80, 33, -1],
      [1060, 385, 315, 75, -11, 1],
    ],
  },
  nimbus: {
    w: 1383,
    h: 626,
    rotores: [
      [460, 45, 230, 65, -12, 1],
      [1200, 195, 200, 75, 30, -1],
      [115, 250, 160, 75, 42, -1],
      [955, 400, 300, 70, -10, 1],
    ],
  },
} satisfies Record<string, { w: number; h: number; rotores: readonly Rotor[] }>;

export type ModeloHelices = keyof typeof MODELOS;

/** Modelo com hélices animadas pelo slug do produto (nimbus-mini-3, heron-survey-pro); null se não houver. */
export function modeloHelices(slug: string | null | undefined): ModeloHelices | null {
  const s = slug ?? '';
  return (Object.keys(MODELOS) as ModeloHelices[]).find((m) => s.startsWith(m)) ?? null;
}

let sequencia = 0;

/**
 * 15. Hélices girando (protótipo: spell.js e spell.css): foto sem as pás + disco em SVG sobre cada
 * motor; depois do pouso a foto com as pás aparece e a camada das hélices sai da página.
 * Uso: <app-drone-helices modelo="heron" alt="..." />. Estilo: styles/efeitos/_helices.scss.
 */
@Component({
  selector: 'app-drone-helices',
  host: { class: 'sp-drone' },
  template: `
    <img [src]="'/images/' + modelo() + '-sem-pas.webp'" [alt]="alt()" decoding="async" />
    @if (girando()) {
      <svg
        class="hz-rot"
        [attr.viewBox]="'0 0 ' + dados().w + ' ' + dados().h"
        aria-hidden="true"
        (animationend)="girando.set(false)"
      >
        <defs>
          <radialGradient [attr.id]="id + 'g'">
            <stop offset="0" stop-color="#d4d7dc" stop-opacity=".05" />
            <stop offset=".55" stop-color="#d4d7dc" stop-opacity=".13" />
            <stop offset=".92" stop-color="#d4d7dc" stop-opacity=".2" />
            <stop offset="1" stop-color="#d4d7dc" stop-opacity="0" />
          </radialGradient>
          <linearGradient [attr.id]="id + 'b'" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stop-color="#6b6e74" />
            <stop offset=".5" stop-color="#45484d" />
            <stop offset="1" stop-color="#2c2e32" />
          </linearGradient>
        </defs>
        @for (r of rotores(); track $index) {
          <g [attr.transform]="r.base">
            <circle [attr.r]="r.rx" [attr.fill]="'url(#' + id + 'g)'" stroke="none" />
            <g>
              <animateTransform
                attributeName="transform"
                type="rotate"
                from="0"
                [attr.to]="r.volta"
                dur="0.18s"
                repeatCount="indefinite"
              />
              @for (a of r.arcos; track $index) {
                <path [attr.d]="a" fill="none" stroke="rgba(230,232,236,.22)" [attr.stroke-width]="r.traco" />
              }
            </g>
            <g opacity=".28" style="filter: blur(1.5px)">
              <animateTransform
                attributeName="transform"
                type="rotate"
                [attr.from]="r.de"
                [attr.to]="r.ate"
                dur="0.9s"
                repeatCount="indefinite"
              />
              <path [attr.d]="r.pa" [attr.fill]="'url(#' + id + 'b)'" stroke="none" />
              <path [attr.d]="r.pa" [attr.fill]="'url(#' + id + 'b)'" stroke="none" transform="rotate(180)" />
            </g>
            <g [attr.transform]="r.hub">
              <ellipse [attr.rx]="r.hubRx" [attr.ry]="r.hubRy" fill="#2a2c30" stroke="#55585e" stroke-width="2" />
            </g>
          </g>
        }
      </svg>
    }
    <img class="sp-parado" [src]="'/images/' + modelo() + '.webp'" alt="" decoding="async" />
  `,
})
export class DroneHelices {
  readonly modelo = input.required<ModeloHelices>();
  readonly alt = input('');

  readonly id = `hz${sequencia++}`;
  /** Some no fim da animação de saída (sp-some): nada fica girando escondido. */
  readonly girando = signal(true);

  protected readonly dados = computed(() => MODELOS[this.modelo()]);
  protected readonly rotores = computed(() =>
    this.dados().rotores.map(([cx, cy, rx, ry, t, d], i) => {
      const k = ry / rx;
      const w = rx * 0.085;
      const pa =
        `M0,-${w * 0.45} C${rx * 0.25},-${w} ${rx * 0.7},-${w * 1.05} ${rx * 0.97},-${w * 0.5} ` +
        `Q${rx},0 ${rx * 0.97},${w * 0.35} C${rx * 0.7},${w * 0.55} ${rx * 0.25},${w * 0.6} 0,${w * 0.45}Z`;
      return {
        rx,
        base: `translate(${cx} ${cy}) rotate(${t}) scale(1 ${k})`,
        volta: String(360 * d),
        traco: rx * 0.07,
        arcos: [1, -1].map(
          (s) => `M${s * rx * 0.96},0 A${rx * 0.96},${rx * 0.96} 0 0 1 ${-s * rx * 0.5},${s * rx * 0.82}`,
        ),
        pa,
        de: String(i * 40),
        ate: String(i * 40 + 360 * d),
        hub: `scale(1 ${1 / k})`,
        hubRx: rx * 0.06,
        hubRy: rx * 0.06 * k * 1.6,
      };
    }),
  );
}
