package com.npjourney.common.converter;

import com.npjourney.common.enums.DbValueEnum;
import jakarta.persistence.AttributeConverter;

/** enum 과 DB 문자열(dbValue) 사이의 변환 로직을 한 곳에 둔다. */
public abstract class AbstractDbValueConverter<E extends Enum<E> & DbValueEnum>
        implements AttributeConverter<E, String> {

    private final Class<E> enumType;

    protected AbstractDbValueConverter(Class<E> enumType) {
        this.enumType = enumType;
    }

    @Override
    public String convertToDatabaseColumn(E attribute) {
        return attribute == null ? null : attribute.dbValue();
    }

    @Override
    public E convertToEntityAttribute(String dbData) {
        if (dbData == null) {
            return null;
        }
        for (E constant : enumType.getEnumConstants()) {
            if (constant.dbValue().equals(dbData)) {
                return constant;
            }
        }
        throw new IllegalArgumentException(enumType.getSimpleName() + " 에 없는 DB 값: " + dbData);
    }
}
