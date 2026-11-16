package com.npjourney.common.converter;

import com.npjourney.common.enums.RegionName;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class RegionNameConverter extends AbstractDbValueConverter<RegionName> {

    public RegionNameConverter() {
        super(RegionName.class);
    }
}
