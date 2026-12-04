import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { SenhaVisivel } from './senha-visivel';

@Component({
  imports: [SenhaVisivel],
  template: `
    <form>
      <app-senha-visivel>
        <input #campoSenha type="password" />
      </app-senha-visivel>
    </form>
  `,
})
class Hospede {}

function montar() {
  const fixture = TestBed.createComponent(Hospede);
  fixture.detectChanges();
  const form: HTMLFormElement = fixture.nativeElement.querySelector('form');
  const input = form.querySelector('input')!;
  const botao = form.querySelector('button')!;
  return { fixture, form, input, botao };
}

describe('SenhaVisivel', () => {
  it('alterna o tipo do input, o rótulo acessível e o estado pressionado', () => {
    const { fixture, input, botao } = montar();
    expect(input.type).toBe('password');
    expect(botao.getAttribute('aria-label')).toBe('Mostrar senha');
    expect(botao.getAttribute('aria-pressed')).toBe('false');

    botao.click();
    fixture.detectChanges();
    expect(input.type).toBe('text');
    expect(botao.getAttribute('aria-label')).toBe('Ocultar senha');
    expect(botao.getAttribute('aria-pressed')).toBe('true');

    botao.click();
    fixture.detectChanges();
    expect(input.type).toBe('password');
    expect(botao.getAttribute('aria-label')).toBe('Mostrar senha');
    expect(botao.getAttribute('aria-pressed')).toBe('false');
  });

  it('devolve o foco ao input e preserva o valor e a seleção ao alternar', () => {
    const { input, botao } = montar();
    input.value = 'SenhaDeTeste1';
    input.focus();
    input.setSelectionRange(2, 6, 'backward');
    botao.focus();

    botao.click();
    expect(document.activeElement).toBe(input);
    expect(input.value).toBe('SenhaDeTeste1');
    expect([input.selectionStart, input.selectionEnd, input.selectionDirection]).toEqual([
      2,
      6,
      'backward',
    ]);

    input.setSelectionRange(4, 4);
    botao.click();
    expect(document.activeElement).toBe(input);
    expect([input.selectionStart, input.selectionEnd]).toEqual([4, 4]);
  });

  it('usa um botão que não envia o formulário', () => {
    const { form, botao } = montar();
    const enviar = vi.fn();
    form.addEventListener('submit', enviar);

    expect(botao.type).toBe('button');
    botao.click();
    expect(enviar).not.toHaveBeenCalled();
  });
});
