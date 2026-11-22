package ru.yandex.practicum.mymarket.model;

import jakarta.persistence.*;

@Entity
@Table(name = "items")
public class Item {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 2000)
    private String description;

    @Lob
    @Column(name = "image")
    private byte[] image;

    @Column(name = "image_content_type")
    private String imageContentType;

    @Column(nullable = false)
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
}