package com.npjourney.common.converter;

import com.npjourney.common.enums.PlaceType;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class PlaceTypeConverter extends AbstractDbValueConverter<PlaceType> {

    public PlaceTypeConverter() {
        super(PlaceType.class);
    }
}
