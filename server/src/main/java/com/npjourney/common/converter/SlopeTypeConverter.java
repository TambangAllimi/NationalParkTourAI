package com.npjourney.common.converter;

import com.npjourney.common.enums.SlopeType;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class SlopeTypeConverter extends AbstractDbValueConverter<SlopeType> {

    public SlopeTypeConverter() {
        super(SlopeType.class);
    }
}
