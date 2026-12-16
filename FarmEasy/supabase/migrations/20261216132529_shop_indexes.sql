create index cart_product on shop.cart(product);
create index item_product on shop.items(product);
create index product_category on shop.products(category);
create index wishlist_product on shop.wishlist(product);
