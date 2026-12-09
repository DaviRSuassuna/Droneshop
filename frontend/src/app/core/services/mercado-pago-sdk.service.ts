import { DOCUMENT, Service, inject } from '@angular/core';
import { environment } from '../../../environments/environment';

const URL_SDK = 'https://sdk.mercadopago.com/js/v2';

export type TipoCampoSeguro = 'cardNumber' | 'expirationDate' | 'securityCode';

export interface CampoSeguro {
  mount(idContainer: string): CampoSeguro;
  unmount(): void;
  on(evento: 'binChange', callback: (dados: { bin: string | null }) => void): void;
  update(opcoes: { settings: object }): void;
}

export interface MetodoCartaoMp {
  id: string;
  payment_type_id: string;
  additional_info_needed: string[];
  issuer?: { id: string | number };
  settings?: { card_number: object; security_code: object }[];
}

export interface MercadoPagoSdk {
  fields: {
    create(
      tipo: TipoCampoSeguro,
      opcoes: {
        placeholder: string;
        srLabel: string;
        ariaRequired: boolean;
        style: Record<string, string>;
        customFonts: { src: string }[];
      },
    ): CampoSeguro;
    createCardToken(dados: {
      cardholderName: string;
      identificationType: 'CPF';
      identificationNumber: string;
    }): Promise<{ id: string } | undefined>;
  };
  getPaymentMethods(opcoes: { bin: string }): Promise<{ results: MetodoCartaoMp[] }>;
  getIssuers(opcoes: { paymentMethodId: string; bin: string }): Promise<{ id: string | number }[]>;
  bricks(): {
    create(
      tipo: 'statusScreen',
      idContainer: string,
      configuracao: object,
    ): Promise<{ unmount(): void }>;
  };
}

type JanelaMercadoPago = Window & {
  MercadoPago?: new (chavePublica: string, opcoes: { locale: 'pt-BR' }) => MercadoPagoSdk;
};

@Service()
export class MercadoPagoSdkService {
  private readonly documento = inject(DOCUMENT);
  private carregamento?: Promise<MercadoPagoSdk>;

  carregar(): Promise<MercadoPagoSdk> {
    this.carregamento ??= this.inicializar().catch((erro: unknown) => {
      this.carregamento = undefined;
      throw erro;
    });
    return this.carregamento;
  }

  private async inicializar(): Promise<MercadoPagoSdk> {
    const janela: JanelaMercadoPago | null = this.documento.defaultView;
    const script = janela?.MercadoPago ? undefined : await this.carregarScript();
    const MercadoPago = janela?.MercadoPago;

    if (!MercadoPago) {
      script?.remove();
      throw new Error('O SDK do Mercado Pago não disponibilizou o construtor.');
    }

    return new MercadoPago(environment.mercadoPagoPublicKey, { locale: 'pt-BR' });
  }

  private carregarScript(): Promise<HTMLScriptElement> {
    return new Promise((resolve, reject) => {
      const script = this.documento.createElement('script');
      script.src = URL_SDK;
      script.async = true;
      script.onload = () => resolve(script);
      script.onerror = () => {
        script.remove();
        reject(new Error('Não foi possível carregar o SDK do Mercado Pago.'));
      };
      this.documento.head.appendChild(script);
    });
  }
}
