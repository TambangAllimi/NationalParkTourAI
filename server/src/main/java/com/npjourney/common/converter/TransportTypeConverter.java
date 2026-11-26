package com.npjourney.common.converter;

import com.npjourney.common.enums.TransportType;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class TransportTypeConverter extends AbstractDbValueConverter<TransportType> {

    public TransportTypeConverter() {
        super(TransportType.class);
    }
}
