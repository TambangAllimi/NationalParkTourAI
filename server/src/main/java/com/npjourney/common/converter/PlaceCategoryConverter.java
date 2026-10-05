package com.npjourney.common.converter;

import com.npjourney.common.enums.PlaceCategory;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class PlaceCategoryConverter extends AbstractDbValueConverter<PlaceCategory> {

    public PlaceCategoryConverter() {
        super(PlaceCategory.class);
    }
}
