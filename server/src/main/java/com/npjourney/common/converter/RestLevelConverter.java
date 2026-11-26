package com.npjourney.common.converter;

import com.npjourney.common.enums.RestLevel;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class RestLevelConverter extends AbstractDbValueConverter<RestLevel> {

    public RestLevelConverter() {
        super(RestLevel.class);
    }
}
