package com.npjourney.common.converter;

import com.npjourney.common.enums.ParkName;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class ParkNameConverter extends AbstractDbValueConverter<ParkName> {

    public ParkNameConverter() {
        super(ParkName.class);
    }
}
