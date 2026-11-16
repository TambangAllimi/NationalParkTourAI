package com.npjourney.common.converter;

import com.npjourney.common.enums.PoiCategory;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class PoiCategoryConverter extends AbstractDbValueConverter<PoiCategory> {

    public PoiCategoryConverter() {
        super(PoiCategory.class);
    }
}
