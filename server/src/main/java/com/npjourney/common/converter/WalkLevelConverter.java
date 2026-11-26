package com.npjourney.common.converter;

import com.npjourney.common.enums.WalkLevel;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class WalkLevelConverter extends AbstractDbValueConverter<WalkLevel> {

    public WalkLevelConverter() {
        super(WalkLevel.class);
    }
}
