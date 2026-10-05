package com.npjourney.common.enums;

/** DB에 저장되는 값(한글 또는 소문자 문자열)을 가진 enum의 공통 인터페이스. */
public interface DbValueEnum {

    String dbValue();
}
