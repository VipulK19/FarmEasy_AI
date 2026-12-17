-- Isolated test store accounts. Re-running never resets inventory or prior orders.
do $seed$
declare f record; p record;
begin
 for f in select * from (values
 ('f2c10000-0000-4000-8000-000000000001','Demo • Asha Jadhav','Kolhapur','Karvir','416001',30),
 ('f2c10000-0000-4000-8000-000000000002','Demo • Vilas Patil','Kolhapur','Panhala','416201',35),
 ('f2c10000-0000-4000-8000-000000000003','Demo • Anita More','Sangli','Miraj','416410',40),
 ('f2c10000-0000-4000-8000-000000000004','Demo • Rohit Chavan','Sangli','Tasgaon','416312',45),
 ('f2c10000-0000-4000-8000-000000000005','Demo • Sujata Shinde','Satara','Wai','412803',50),
 ('f2c10000-0000-4000-8000-000000000006','Demo • Mahesh Pawar','Satara','Phaltan','415523',30),
 ('f2c10000-0000-4000-8000-000000000007','Demo • Manisha Gaikwad','Pune','Baramati','413102',35),
 ('f2c10000-0000-4000-8000-000000000008','Demo • Sameer Kadam','Pune','Junnar','410502',40),
 ('f2c10000-0000-4000-8000-000000000009','Demo • Meera Deshmukh','Nashik','Niphad','422303',45),
 ('f2c10000-0000-4000-8000-000000000010','Demo • Sagar Wagh','Nashik','Sinnar','422103',50),
 ('f2c10000-0000-4000-8000-000000000011','Demo • Revati Salvi','Ratnagiri','Dapoli','415712',30),
 ('f2c10000-0000-4000-8000-000000000012','Demo • Dinesh Sawant','Ratnagiri','Chiplun','415605',35),
 ('f2c10000-0000-4000-8000-000000000013','Demo • Leela Bhosale','Solapur','Pandharpur','413304',40),
 ('f2c10000-0000-4000-8000-000000000014','Demo • Prakash Mali','Jalgaon','Raver','425508',45),
 ('f2c10000-0000-4000-8000-000000000015','Demo • Nisha Kale','Ahilyanagar','Rahuri','413705',50)
 ) x(id,name,district,village,pin,fee) loop
 insert into shop.sellers(id,name,district,state,status,demo,bio,pickup,pickup_cod)
 values(f.id::uuid,f.name,f.district,'Maharashtra','approved',true,
 'Demonstration farm in '||f.village||'. Fictional profile for retail and bulk testing.',
 f.village||' demo farm gate • '||f.pin||' • 8 am to 4 pm • no actual collection',true)
 on conflict(id) do nothing;
 if not exists(select from shop.sellers where id=f.id::uuid and demo) then raise exception 'Identity conflict'; end if;
 insert into shop.zones(seller,pin,fee,cod)
 select f.id::uuid,z.pin,z.fee*100,true from (values(f.pin,f.fee),('411001',80),('400001',100),('416003',70)) z(pin,fee)
 on conflict do nothing;
 end loop;
 for p in select * from (values
 ('f2c20000-0000-4000-8000-000000000001','f2c10000-0000-4000-8000-000000000001','Indrayani rice','Grains','kg',7200,6500,10,93,'Premium',30,'Cleaned and stored dry','Open field','produce/28.jpg'),
 ('f2c20000-0000-4000-8000-000000000002','f2c10000-0000-4000-8000-000000000001','Potato','Vegetables','kg',2200,2000,10,96,'Grade B',2,'Sorted after harvest','Open field','produce/3.jpg'),
 ('f2c20000-0000-4000-8000-000000000003','f2c10000-0000-4000-8000-000000000001','Cabbage','Vegetables','kg',1800,1600,10,99,'Grade A',1,'Sorted after harvest','Open field','produce/8.jpg'),
 ('f2c20000-0000-4000-8000-000000000004','f2c10000-0000-4000-8000-000000000001','Carrot','Vegetables','kg',4200,3800,10,102,'Premium',2,'Sorted after harvest','Open field','produce/5.jpg'),
 ('f2c20000-0000-4000-8000-000000000005','f2c10000-0000-4000-8000-000000000002','Green chilli','Spices','kg',6200,5600,15,105,'Grade B',1,'Sorted after harvest','Mixed cropping','produce/22.jpg'),
 ('f2c20000-0000-4000-8000-000000000006','f2c10000-0000-4000-8000-000000000002','Dried turmeric fingers','Spices','kg',16700,15000,15,108,'Grade A',31,'Cleaned and stored dry','Mixed cropping','produce/24.jpg'),
 ('f2c20000-0000-4000-8000-000000000007','f2c10000-0000-4000-8000-000000000002','Indrayani rice','Organic produce','quintal',740000,666000,2,8,'Premium',31,'Cleaned and stored dry','Organic practices (demo only)','produce/28.jpg'),
 ('f2c20000-0000-4000-8000-000000000008','f2c10000-0000-4000-8000-000000000002','Green gram (moong)','Pulses','kg',11200,10100,15,114,'Grade B',31,'Cleaned and stored dry','Mixed cropping','produce/26.jpg'),
 ('f2c20000-0000-4000-8000-000000000009','f2c10000-0000-4000-8000-000000000003','Table grapes','Fruits','kg',9900,8900,20,117,'Grade A',1,'Sorted after harvest','Open field','produce/15.jpg'),
 ('f2c20000-0000-4000-8000-000000000010','f2c10000-0000-4000-8000-000000000003','Dried turmeric fingers','Spices','kg',16900,15200,20,120,'Premium',32,'Cleaned and stored dry','Open field','produce/24.jpg'),
 ('f2c20000-0000-4000-8000-000000000011','f2c10000-0000-4000-8000-000000000003','Pomegranate','Fruits','kg',11900,10700,20,123,'Grade B',1,'Sorted after harvest','Open field','produce/16.jpg'),
 ('f2c20000-0000-4000-8000-000000000012','f2c10000-0000-4000-8000-000000000003','Ginger','Spices','kg',8400,7600,20,126,'Grade A',2,'Sorted after harvest','Open field','produce/23.jpg'),
 ('f2c20000-0000-4000-8000-000000000013','f2c10000-0000-4000-8000-000000000004','Table grapes','Fruits','kg',9500,8600,25,129,'Premium',1,'Sorted after harvest','Mixed cropping','produce/15.jpg'),
 ('f2c20000-0000-4000-8000-000000000014','f2c10000-0000-4000-8000-000000000004','Toor dal','Organic produce','kg',12000,10800,25,132,'Grade B',33,'Cleaned and stored dry','Organic practices (demo only)','produce/27.jpg'),
 ('f2c20000-0000-4000-8000-000000000015','f2c10000-0000-4000-8000-000000000004','Guava','Fruits','kg',4500,4100,25,135,'Grade A',1,'Sorted after harvest','Mixed cropping','produce/17.jpg'),
 ('f2c20000-0000-4000-8000-000000000016','f2c10000-0000-4000-8000-000000000004','Green chilli','Spices','kg',6000,5400,25,138,'Premium',2,'Sorted after harvest','Mixed cropping','produce/22.jpg'),
 ('f2c20000-0000-4000-8000-000000000017','f2c10000-0000-4000-8000-000000000005','Ginger','Spices','kg',8200,7400,10,141,'Grade B',1,'Sorted after harvest','Open field','produce/23.jpg'),
 ('f2c20000-0000-4000-8000-000000000018','f2c10000-0000-4000-8000-000000000005','Green peas','Vegetables','kg',6700,6000,10,144,'Grade A',2,'Sorted after harvest','Open field','produce/11.jpg'),
 ('f2c20000-0000-4000-8000-000000000019','f2c10000-0000-4000-8000-000000000005','Strawberry','Fruits','kg',23200,20900,10,147,'Premium',1,'Sorted after harvest','Open field','produce/14.jpg'),
 ('f2c20000-0000-4000-8000-000000000020','f2c10000-0000-4000-8000-000000000005','Cauliflower','Vegetables','kg',3000,2700,10,150,'Grade B',2,'Sorted after harvest','Open field','produce/4.jpg'),
 ('f2c20000-0000-4000-8000-000000000021','f2c10000-0000-4000-8000-000000000006','Pomegranate','Organic produce','kg',11900,10700,15,153,'Grade A',1,'Sorted after harvest','Organic practices (demo only)','produce/16.jpg'),
 ('f2c20000-0000-4000-8000-000000000022','f2c10000-0000-4000-8000-000000000006','Whole wheat','Grains','tonne',4200000,3780000,2,8,'Premium',35,'Cleaned and stored dry','Mixed cropping','produce/30.jpg'),
 ('f2c20000-0000-4000-8000-000000000023','f2c10000-0000-4000-8000-000000000006','Pearl millet (bajra)','Grains','kg',4600,4100,15,159,'Grade B',35,'Cleaned and stored dry','Mixed cropping','produce/29.jpg'),
 ('f2c20000-0000-4000-8000-000000000024','f2c10000-0000-4000-8000-000000000006','Pumpkin','Vegetables','kg',2600,2300,15,162,'Grade A',2,'Sorted after harvest','Mixed cropping','produce/20.jpg'),
 ('f2c20000-0000-4000-8000-000000000025','f2c10000-0000-4000-8000-000000000007','Tomato','Vegetables','kg',3200,2900,20,165,'Premium',1,'Sorted after harvest','Open field','produce/1.jpg'),
 ('f2c20000-0000-4000-8000-000000000026','f2c10000-0000-4000-8000-000000000007','Cucumber','Vegetables','kg',3000,2700,20,168,'Grade B',2,'Sorted after harvest','Open field','produce/9.jpg'),
 ('f2c20000-0000-4000-8000-000000000027','f2c10000-0000-4000-8000-000000000007','Carrot','Vegetables','kg',4200,3800,20,171,'Grade A',1,'Sorted after harvest','Open field','produce/5.jpg'),
 ('f2c20000-0000-4000-8000-000000000028','f2c10000-0000-4000-8000-000000000007','Beetroot','Organic produce','kg',3200,2900,20,174,'Premium',2,'Sorted after harvest','Organic practices (demo only)','produce/12.jpg'),
 ('f2c20000-0000-4000-8000-000000000029','f2c10000-0000-4000-8000-000000000008','Onion','Vegetables','kg',2900,2600,25,177,'Grade B',1,'Sorted after harvest','Mixed cropping','produce/2.jpg'),
 ('f2c20000-0000-4000-8000-000000000030','f2c10000-0000-4000-8000-000000000008','Tomato','Vegetables','kg',3400,3100,25,180,'Grade A',2,'Sorted after harvest','Mixed cropping','produce/1.jpg'),
 ('f2c20000-0000-4000-8000-000000000031','f2c10000-0000-4000-8000-000000000008','Capsicum','Vegetables','kg',6600,5900,25,183,'Premium',1,'Sorted after harvest','Mixed cropping','produce/10.jpg'),
 ('f2c20000-0000-4000-8000-000000000032','f2c10000-0000-4000-8000-000000000008','Cabbage','Vegetables','kg',2000,1800,25,186,'Grade B',2,'Sorted after harvest','Mixed cropping','produce/8.jpg'),
 ('f2c20000-0000-4000-8000-000000000033','f2c10000-0000-4000-8000-000000000009','Table grapes','Fruits','kg',9900,8900,10,189,'Grade A',1,'Sorted after harvest','Open field','produce/15.jpg'),
 ('f2c20000-0000-4000-8000-000000000034','f2c10000-0000-4000-8000-000000000009','Onion','Vegetables','kg',3100,2800,10,192,'Premium',2,'Sorted after harvest','Open field','produce/2.jpg'),
 ('f2c20000-0000-4000-8000-000000000035','f2c10000-0000-4000-8000-000000000009','Whole wheat','Organic produce','kg',4200,3800,10,195,'Grade B',38,'Cleaned and stored dry','Organic practices (demo only)','produce/30.jpg'),
 ('f2c20000-0000-4000-8000-000000000036','f2c10000-0000-4000-8000-000000000009','Green peas','Vegetables','kg',6900,6200,10,198,'Grade A',2,'Sorted after harvest','Open field','produce/11.jpg'),
 ('f2c20000-0000-4000-8000-000000000037','f2c10000-0000-4000-8000-000000000010','Pearl millet (bajra)','Grains','kg',4200,3800,15,201,'Premium',39,'Cleaned and stored dry','Mixed cropping','produce/29.jpg'),
 ('f2c20000-0000-4000-8000-000000000038','f2c10000-0000-4000-8000-000000000010','Tomato','Vegetables','kg',3200,2900,15,204,'Grade B',2,'Sorted after harvest','Mixed cropping','produce/1.jpg'),
 ('f2c20000-0000-4000-8000-000000000039','f2c10000-0000-4000-8000-000000000010','Brinjal','Vegetables','kg',4400,4000,15,207,'Grade A',1,'Sorted after harvest','Mixed cropping','produce/6.jpg'),
 ('f2c20000-0000-4000-8000-000000000040','f2c10000-0000-4000-8000-000000000010','Cucumber','Vegetables','kg',3000,2700,15,210,'Premium',2,'Sorted after harvest','Mixed cropping','produce/9.jpg'),
 ('f2c20000-0000-4000-8000-000000000041','f2c10000-0000-4000-8000-000000000011','Coconut','Fruits','piece',4400,4000,20,213,'Grade B',1,'Sorted after harvest','Open field','produce/19.jpg'),
 ('f2c20000-0000-4000-8000-000000000042','f2c10000-0000-4000-8000-000000000011','Cashew kernels','Organic produce','kg',78200,70400,20,216,'Grade A',40,'Cleaned and stored dry','Organic practices (demo only)','produce/21.jpg'),
 ('f2c20000-0000-4000-8000-000000000043','f2c10000-0000-4000-8000-000000000011','Black pepper','Spices','kg',58200,52400,20,219,'Premium',40,'Cleaned and stored dry','Open field','produce/25.jpg'),
 ('f2c20000-0000-4000-8000-000000000044','f2c10000-0000-4000-8000-000000000011','Ripe bananas','Fruits','dozen',5700,5100,20,222,'Grade B',2,'Sorted after harvest','Open field','produce/13.jpg'),
 ('f2c20000-0000-4000-8000-000000000045','f2c10000-0000-4000-8000-000000000012','Coconut','Fruits','piece',4600,4100,25,225,'Grade A',1,'Sorted after harvest','Mixed cropping','produce/19.jpg'),
 ('f2c20000-0000-4000-8000-000000000046','f2c10000-0000-4000-8000-000000000012','Guava','Fruits','kg',4900,4400,25,228,'Premium',2,'Sorted after harvest','Mixed cropping','produce/17.jpg'),
 ('f2c20000-0000-4000-8000-000000000047','f2c10000-0000-4000-8000-000000000012','Papaya','Fruits','kg',3400,3100,25,231,'Grade B',1,'Sorted after harvest','Mixed cropping','produce/18.jpg'),
 ('f2c20000-0000-4000-8000-000000000048','f2c10000-0000-4000-8000-000000000012','Pumpkin','Vegetables','kg',2600,2300,25,234,'Grade A',2,'Sorted after harvest','Mixed cropping','produce/20.jpg'),
 ('f2c20000-0000-4000-8000-000000000049','f2c10000-0000-4000-8000-000000000013','Pomegranate','Organic produce','kg',11500,10400,10,237,'Premium',1,'Sorted after harvest','Organic practices (demo only)','produce/16.jpg'),
 ('f2c20000-0000-4000-8000-000000000050','f2c10000-0000-4000-8000-000000000013','Toor dal','Pulses','kg',12000,10800,10,240,'Grade B',42,'Cleaned and stored dry','Open field','produce/27.jpg'),
 ('f2c20000-0000-4000-8000-000000000051','f2c10000-0000-4000-8000-000000000013','Green gram (moong)','Pulses','kg',11000,9900,10,243,'Grade A',42,'Cleaned and stored dry','Open field','produce/26.jpg'),
 ('f2c20000-0000-4000-8000-000000000052','f2c10000-0000-4000-8000-000000000013','Bhindi','Vegetables','kg',5500,5000,10,246,'Premium',2,'Sorted after harvest','Open field','produce/7.jpg'),
 ('f2c20000-0000-4000-8000-000000000053','f2c10000-0000-4000-8000-000000000014','Ripe bananas','Fruits','dozen',5700,5100,15,249,'Grade B',1,'Sorted after harvest','Mixed cropping','produce/13.jpg'),
 ('f2c20000-0000-4000-8000-000000000054','f2c10000-0000-4000-8000-000000000014','Papaya','Fruits','kg',3200,2900,15,252,'Grade A',2,'Sorted after harvest','Mixed cropping','produce/18.jpg'),
 ('f2c20000-0000-4000-8000-000000000055','f2c10000-0000-4000-8000-000000000014','Whole wheat','Grains','kg',4000,3600,15,255,'Premium',43,'Cleaned and stored dry','Mixed cropping','produce/30.jpg'),
 ('f2c20000-0000-4000-8000-000000000056','f2c10000-0000-4000-8000-000000000014','Green chilli','Organic produce','kg',6200,5600,15,258,'Grade B',2,'Sorted after harvest','Organic practices (demo only)','produce/22.jpg'),
 ('f2c20000-0000-4000-8000-000000000057','f2c10000-0000-4000-8000-000000000015','Onion','Vegetables','quintal',310000,279000,2,8,'Grade A',1,'Sorted after harvest','Open field','produce/2.jpg'),
 ('f2c20000-0000-4000-8000-000000000058','f2c10000-0000-4000-8000-000000000015','Cauliflower','Vegetables','kg',3200,2900,20,264,'Premium',2,'Sorted after harvest','Open field','produce/4.jpg'),
 ('f2c20000-0000-4000-8000-000000000059','f2c10000-0000-4000-8000-000000000015','Potato','Vegetables','kg',2600,2300,20,267,'Grade B',1,'Sorted after harvest','Open field','produce/3.jpg'),
 ('f2c20000-0000-4000-8000-000000000060','f2c10000-0000-4000-8000-000000000015','Beetroot','Vegetables','kg',3600,3200,20,270,'Grade A',2,'Sorted after harvest','Open field','produce/12.jpg')
 ) x(id,seller,name,category,unit,price,bulk,minimum,stock,grade,age,freshness,farming,url) loop
 insert into shop.products(id,seller,category,name,description,unit,price,discount,grade,harvested,freshness,farming,bulk_min,bulk_price)
 values(p.id::uuid,p.seller::uuid,p.category,p.name,'Demo lot of '||lower(p.name)||' from '||
 (select district from shop.sellers where id=p.seller::uuid)||'. Sold by the '||p.unit||'. Bulk rate from '||p.minimum||' units. Reference image only.',
 p.unit,p.price,0,p.grade,current_date-p.age,p.freshness,p.farming,p.minimum,p.bulk)
 on conflict(id) do nothing;
 if found then
 insert into shop.inventory(product,stock) values(p.id::uuid,p.stock);
 insert into shop.images(product,path) values(p.id::uuid,p.url||'#lot-'||p.id);
 else
 update shop.images set path=p.url||'#lot-'||p.id where product=p.id::uuid and path like 'https://%.wikimedia.org/%#lot-%';
 end if;
 end loop;
end $seed$;
