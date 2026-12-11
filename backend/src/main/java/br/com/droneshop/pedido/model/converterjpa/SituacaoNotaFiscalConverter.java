package br.com.droneshop.pedido.model.converterjpa;

import br.com.droneshop.pedido.model.SituacaoNotaFiscal;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class SituacaoNotaFiscalConverter implements AttributeConverter<SituacaoNotaFiscal, Long> {

    @Override
    public Long convertToDatabaseColumn(SituacaoNotaFiscal situacao) {
        return situacao == null ? null : situacao.getId();
    }

    @Override
    public SituacaoNotaFiscal convertToEntityAttribute(Long id) {
        return SituacaoNotaFiscal.valueOf(id);
    }
}
