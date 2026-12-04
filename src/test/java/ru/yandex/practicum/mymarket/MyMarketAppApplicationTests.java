package ru.yandex.practicum.mymarket;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class MyMarketAppApplicationTests {

	@Test
	void contextLoads() {
	}
}