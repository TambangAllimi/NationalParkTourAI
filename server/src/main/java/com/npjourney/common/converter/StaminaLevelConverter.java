package com.npjourney.common.converter;

import com.npjourney.common.enums.StaminaLevel;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class StaminaLevelConverter extends AbstractDbValueConverter<StaminaLevel> {

    public StaminaLevelConverter() {
        super(StaminaLevel.class);
    }
}
