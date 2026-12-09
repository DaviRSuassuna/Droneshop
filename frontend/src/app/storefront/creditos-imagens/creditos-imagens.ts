import { Component } from '@angular/core';
import { environment } from '../../../environments/environment';
import { CREDITOS_IMAGENS, LINKS_LICENCAS } from './creditos-imagens.dados';

@Component({
  selector: 'app-creditos-imagens',
  templateUrl: './creditos-imagens.html',
  styleUrl: './creditos-imagens.scss',
})
export class CreditosImagens {
  protected readonly creditos = CREDITOS_IMAGENS;
  protected readonly licencas = LINKS_LICENCAS;
  protected readonly apiUrl = environment.apiUrl.replace(/\/$/, '');
}
