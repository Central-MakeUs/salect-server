-- 공백과 _만 다른 이름을 같은 상품으로 찾는다. 쿼리의 식이 이 식과 똑같아야 인덱스를 쓴다 (ProductRepository)
create index idx_products_brand_spaceless_name on products (brand, translate(name, ' _', ''));
