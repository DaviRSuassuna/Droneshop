import { Component, input } from '@angular/core';

export type TipoDesenho = 'film' | 'insp' | 'map' | 'agro';

let sequencia = 0;

/**
 * Desenho técnico de linha (protótipo: desenhos.js): filmagem, inspeção, mapeamento e agro.
 * Usado em "O que você vai voar?" da capa e nos setores de Empresas.
 * Uso: <app-desenho tipo="map" />. Estilo: styles/efeitos/_desenhos.scss.
 */
@Component({
  selector: 'app-desenho',
  host: { 'aria-hidden': 'true' },
  template: `
    <svg class="dz" viewBox="0 0 300 200" preserveAspectRatio="xMidYMid meet">
      @switch (tipo()) {
        @case ('film') {
          <path class="soft" d="M20 138 C70 112 100 128 150 108 S240 88 280 100" />
          <path class="soft" d="M20 152 C80 136 125 150 180 134 S250 128 280 136" />
          <path d="M20 166 C90 156 145 170 200 156 S260 152 280 158" />
          <circle class="soft" cx="206" cy="66" r="18" />
          <path class="soft" d="M206 40v-8M206 100v-8M180 66h-8M240 66h-8" />
          <path d="M44 28H28v16M256 28h16v16M44 176H28v-16M256 176h16v-16" />
          <path class="soft" d="M100 28v148M200 28v148M28 77h244M28 127h244" stroke-dasharray="1 4" />
          <path class="hot draw" d="M64 140 C96 104 142 86 196 72" />
          <circle class="dot" cx="196" cy="72" r="3.2" />
          <circle class="rec" cx="40" cy="20" r="2.6" />
          <text x="47" y="23">REC 00:01:24</text>
          <text x="272" y="23" text-anchor="end">4K 60 · 10-bit</text>
          <text x="32" y="192">ISO 100 · 1/120</text>
          <text x="268" y="192" text-anchor="end">BAT 87%</text>
        }
        @case ('insp') {
          <path d="M110 186 138 22h24l28 164" />
          <path d="M138 22h24M134 46h32M128 82h44M121 122h58M114 162h72" />
          <path
            class="soft"
            d="M134 46l38 36M166 46l-38 36M128 82l51 40M172 82l-51 40M121 122l65 40M179 122l-65 40"
          />
          <path d="M118 46h-20M182 46h20M96 46v6M204 46v6" />
          <circle class="soft" cx="222" cy="98" r="12" />
          <circle class="soft" cx="222" cy="98" r="24" />
          <circle class="soft" cx="222" cy="98" r="38" />
          <circle class="hot draw" cx="222" cy="98" r="5" />
          <path class="hot" d="M222 78v9M222 109v9M202 98h9M233 98h9" />
          <rect class="tag" x="236" y="62" width="50" height="16" rx="3" />
          <text x="261" y="73" text-anchor="middle" class="ink">87,4 °C</text>
          <text x="20" y="22">TÉRMICA · IRONBOW</text>
          <rect class="soft" x="20" y="150" width="6" height="36" />
          <text x="32" y="156">92°</text>
          <text x="32" y="188">18°</text>
        }
        @case ('map') {
          <g class="soft">
            <path
              d="M30 24v152M70 24v152M110 24v152M150 24v152M190 24v152M230 24v152M270 24v152M30 24h240M30 62h240M30 100h240M30 138h240M30 176h240"
            />
          </g>
          <path class="hot draw" d="M48 40H252V70H48V100H252V130H48V160H252" />
          <circle class="dot" cx="48" cy="40" r="3.2" />
          <circle class="ring" cx="252" cy="160" r="4" />
          <path class="soft" d="M262 40v30M258 40h8M258 70h8" />
          <text x="270" y="58" class="sm">75%</text>
          <text x="30" y="194">GSD 1,2 cm/px</text>
          <text x="270" y="194" text-anchor="end">120 m AGL</text>
          <text x="30" y="16">ROTA 03 · 2,1 km²</text>
        }
        @case ('agro') {
          <defs>
            <clipPath [attr.id]="id"><path d="M62 52 160 30 246 78 222 172 82 160Z" /></clipPath>
          </defs>
          <g class="soft" [attr.clip-path]="'url(#' + id + ')'">
            <path
              d="M20 190 150 0M36 190 166 0M52 190 182 0M68 190 198 0M84 190 214 0M100 190 230 0M116 190 246 0M132 190 262 0M148 190 278 0M164 190 294 0M180 190 310 0M196 190 326 0M212 190 342 0"
            />
          </g>
          <path class="hot draw" d="M62 52 160 30 246 78 222 172 82 160Z" />
          <path class="soft" d="M96 120 C130 104 168 108 206 92" stroke-dasharray="3 3" />
          <circle class="dot" cx="156" cy="104" r="3.2" />
          <rect class="tag" x="166" y="112" width="96" height="30" rx="3" />
          <text x="173" y="124" class="ink">TALHÃO 07</text>
          <text x="173" y="136">48 ha · NDVI 0,72</text>
          <text x="20" y="22">MAPA DE VIGOR · 14 OUT</text>
        }
      }
    </svg>
  `,
})
export class Desenho {
  readonly tipo = input.required<TipoDesenho>();
  readonly id = `dz${sequencia++}`;
}
