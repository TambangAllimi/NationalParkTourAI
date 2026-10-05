package com.npjourney;

import org.springframework.boot.SpringApplication;

public class TestNationalParkTourAiApplication {

	public static void main(String[] args) {
		SpringApplication.from(NationalParkTourAiApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
