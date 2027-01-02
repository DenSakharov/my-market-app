package ru.yandex.practicum.mymarket.testdata;

import com.github.javafaker.Faker;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.Order;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class TestDataFactory {

    public static final Long USER_ID = 1L;

    public static final String IMAGE_CONTENT_TYPE = "image/png";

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
                imageBytes(),
                IMAGE_CONTENT_TYPE,
                randomPrice()
        );
    }

    public List<ItemDto> createItemDtoList(int itemCount) {
        return IntStream
                .range(0, itemCount)
                .mapToObj(i -> createItemDto())
                .toList();
    }

    public ItemDto createItemDto() {
        return new ItemDto(
                faker.number().numberBetween(1L, 100_000L),
                faker.commerce().productName(),
                faker.lorem().sentence(),
                faker.lorem().sentence(),
                randomPrice(),
                faker.number().numberBetween(1, 10)
                );
    }

    public ItemDto createItemDto(Item item, int count) {
        return new ItemDto(
                item.getId(),
                item.getTitle(),
                item.getDescription(),
                "/items/" + item.getId() + "/image",
                item.getPrice(),
                count
        );
    }

    public Order createOrder(Long id, Item item, int count) {
        var order = new Order(USER_ID, item.getPrice() * count);
        ReflectionTestUtils.setField(order, "id", id);
        return order;
    }

    public Item createItem(Long id) {
        var item = createItem();
        ReflectionTestUtils.setField(item, "id", id);
        return item;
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

    public FilePart createImage() {
        return createImage(imageBytes());
    }

    public FilePart createImage(byte[] content) {
        FilePart filePart = mock(FilePart.class);

        when(filePart.content())
                .thenReturn(Flux.defer(() ->
                        Flux.just(
                                DefaultDataBufferFactory.sharedInstance.wrap(content)
                        )
                ));

        return filePart;
    }

    public byte[] imageBytes() {
        var image = new BufferedImage(
                1, 1, BufferedImage.TYPE_INT_RGB
        );

        try (var output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Не удалось создать тестовое изображение", e
            );
        }
    }

    private long randomPrice() {
        return faker.number().numberBetween(1L, 100_000L);
    }
}