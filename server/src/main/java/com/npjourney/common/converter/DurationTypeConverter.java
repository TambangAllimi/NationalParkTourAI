package com.npjourney.common.converter;

import com.npjourney.common.enums.DurationType;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class DurationTypeConverter extends AbstractDbValueConverter<DurationType> {

    public DurationTypeConverter() {
        super(DurationType.class);
    }
}
