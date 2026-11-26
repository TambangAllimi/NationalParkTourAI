package com.npjourney.common.converter;

import com.npjourney.common.enums.AddedVia;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class AddedViaConverter extends AbstractDbValueConverter<AddedVia> {

    public AddedViaConverter() {
        super(AddedVia.class);
    }
}
