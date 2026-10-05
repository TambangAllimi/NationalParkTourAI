package com.npjourney.common.converter;

import com.npjourney.common.enums.EditType;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class EditTypeConverter extends AbstractDbValueConverter<EditType> {

    public EditTypeConverter() {
        super(EditType.class);
    }
}
