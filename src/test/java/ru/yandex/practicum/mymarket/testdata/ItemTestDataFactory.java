package ru.yandex.practicum.mymarket.testdata;

import com.github.javafaker.Faker;
import org.springframework.mock.web.MockMultipartFile;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.model.Item;

import java.util.Locale;
import java.util.Random;

public final class ItemTestDataFactory {

    public static final String IMAGE_CONTENT_TYPE = "image/png";

    private static final byte[] IMAGE_BYTES = {1, 2, 3};

    private final Faker faker = new Faker(
            Locale.forLanguageTag("ru"),
            new Random(42)
    );

    public CreateItemRequest createRequest() {
        CreateItemRequest request = new CreateItemRequest();
        request.setTitle(faker.commerce().productName());
        request.setDescription(faker.lorem().sentence());
        request.setPrice(randomPrice());
        return request;
    }

    public Item createItem() {
        return new Item(
                faker.commerce().productName(),
                faker.lorem().sentence(),
                IMAGE_BYTES.clone(),
                IMAGE_CONTENT_TYPE,
                randomPrice()
        );
    }

    public Item createItem(byte[] image, String contentType) {
        return new Item(
                faker.commerce().productName(),
                faker.lorem().sentence(),
                image == null ? null : image.clone(),
                contentType,
                randomPrice()
        );
    }

    public Item createItem(
            String title,
            String description,
            byte[] image,
            String contentType,
            long price
    ) {
        return new Item(
                title,
                description,
                image == null ? null : image.clone(),
                contentType,
                price
        );
    }

    public MockMultipartFile createImage() {
        return createImage(IMAGE_BYTES);
    }

    public MockMultipartFile createImage(byte[] content) {
        return new MockMultipartFile(
                "image",
                "photo.png",
                IMAGE_CONTENT_TYPE,
                content
        );
    }

    public byte[] imageBytes() {
        return IMAGE_BYTES.clone();
    }

    private long randomPrice() {
        return faker.number().numberBetween(1L, 100_000L);
    }
}