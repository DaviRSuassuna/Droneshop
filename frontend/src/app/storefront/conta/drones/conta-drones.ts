import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DroneDaConta } from '../../../core/models/compra.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { ContaService } from '../../../core/services/conta.service';

/** "Minha conta > Meus drones" (#88): série, garantia e registro ANAC dos drones comprados. */
@Component({
  selector: 'app-conta-drones',
  imports: [RouterLink, DatePipe, FormsModule],
  templateUrl: './conta-drones.html',
  styleUrl: './conta-drones.scss',
})
export class ContaDrones implements OnInit {
  private readonly avisos = inject(AvisoService);
  private readonly conta = inject(ContaService);

  readonly drones = signal<DroneDaConta[]>([]);
  readonly carregado = signal(false);
  readonly mensagem = signal<{ id: number; texto: string; ok: boolean } | null>(null);
  registros: Record<number, string> = {};

  ngOnInit(): void {
    this.conta.drones().subscribe((d) => {
      this.drones.set(d);
      this.registros = Object.fromEntries(d.map((x) => [x.idUnidade, x.registroAnac ?? '']));
      this.carregado.set(true);
    });
  }

  salvar(d: DroneDaConta): void {
    this.conta.registrarAnac(d.idUnidade, (this.registros[d.idUnidade] ?? '').trim()).subscribe({
      next: () => this.mensagem.set({ id: d.idUnidade, texto: 'Registro salvo.', ok: true }),
      error: (e) => this.avisos.mostrarErro(e, 'Não foi possível salvar.',
        (texto) => this.mensagem.set({ id: d.idUnidade, texto, ok: false })),
    });
  }
}
