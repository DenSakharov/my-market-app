package ru.yandex.practicum.mymarket.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("items")
public class Item {
    @Id
    private Long id;

    private String title;
    private String description;
    private byte[] image;
    private String imageContentType;
    private long price;

    protected Item() {
    }

    public Item(String title, String description, byte[] image,
                String imageContentType, long price) {
        this.title = title;
        this.description = description;
        this.image = image;
        this.imageContentType = imageContentType;
        this.price = price;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public byte[] getImage() {
        return image;
    }

    public String getImageContentType() {
        return imageContentType;
    }

    public long getPrice() {
        return price;
    }

    @JsonCreator
    public static Item fromJson(
            @JsonProperty("id") Long id,
            @JsonProperty("title") String title,
            @JsonProperty("description") String description,
            @JsonProperty("image") byte[] image,
            @JsonProperty("imageContentType") String imageContentType,
            @JsonProperty("price") long price) {
        Item item = new Item(
                title,
                description,
                image,
                imageContentType,
                price
        );

        item.id = id;

        return item;
    }
}