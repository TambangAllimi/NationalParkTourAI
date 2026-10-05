package com.npjourney.common.converter;

import com.npjourney.common.enums.Difficulty;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class DifficultyConverter extends AbstractDbValueConverter<Difficulty> {

    public DifficultyConverter() {
        super(Difficulty.class);
    }
}
