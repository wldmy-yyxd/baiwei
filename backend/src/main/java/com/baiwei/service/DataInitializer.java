package com.baiwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.entity.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Idempotent seed data with BCrypt passwords (seed.sql only holds announcements/help docs).
 * Demo accounts: admin/admin123, merchant1/merchant123 (川香小馆), user1~3/user123456.
 */
@Component
public class DataInitializer implements ApplicationRunner {
    private final CoreService core;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final boolean demoEnabled;

    public DataInitializer(CoreService core, PasswordEncoder encoder, JdbcTemplate jdbc,
                           @Value("${baiwei.demo.enabled:true}") boolean demoEnabled) {
        this.core = core; this.encoder = encoder; this.jdbc = jdbc; this.demoEnabled = demoEnabled;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!demoEnabled) return; // DEMO_ENABLED=false: no known-password seed accounts
        SysUser admin = ensureUser("admin", "admin123", "管理员", "ADMIN");
        if (admin == null) return; // seed admin was deleted on purpose; do not resurrect it
        SysUser merchantUser = ensureUser("merchant1", "merchant123", "川香小馆店长", "MERCHANT");
        if (merchantUser == null) return;
        ensureUser("user1", "user123456", "小明", "USER");
        ensureUser("user2", "user123456", "小红", "USER");
        ensureUser("user3", "user123456", "小刚", "USER");

        Merchant merchant = core.merchants().selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, merchantUser.getId()));
        if (merchant == null) {
            merchant = new Merchant();
            merchant.setOwnerUserId(merchantUser.getId());
            merchant.setName("川香小馆");
            merchant.setIntro("主打川味家常菜，麻辣鲜香，适合多人聚餐。");
            merchant.setPhone("13800000001");
            merchant.setOpen(true);
            merchant.setDiningTypes("DINE_IN,TAKEAWAY");
            merchant.setPackagingFee(new BigDecimal("2.00"));
            merchant.setEnabled(true);
            core.merchants().insert(merchant);
        }
        Long dishCount = core.dishes().selectCount(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getMerchantId, merchant.getId()));
        if (dishCount == null || dishCount == 0) seedMenu(merchant.getId());
    }

    private SysUser ensureUser(String username, String password, String nickname, String role) {
        SysUser u = core.users().selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (u != null) return u;
        // A logically-deleted seed account must stay deleted (no resurrection
        // with the well-known demo password on restart).
        Integer deleted = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username = ? AND deleted = 1", Integer.class, username);
        if (deleted != null && deleted > 0) return null;
        u = new SysUser();
        u.setUsername(username);
        u.setPassword(encoder.encode(password));
        u.setNickname(nickname);
        u.setRole(role);
        u.setTaste("ANY");
        u.setEnabled(true);
        u.setFailCount(0);
        core.users().insert(u);
        return u;
    }

    private record SeedDish(String name, String desc, String tags, boolean stockEnabled, int stock,
                            String[][] specs) {}

    private void seedMenu(Long merchantId) {
        String[] categoryNames = {"主食", "热菜", "蔬菜", "汤品", "凉菜"};
        Long[] catIds = new Long[categoryNames.length];
        for (int i = 0; i < categoryNames.length; i++) {
            DishCategory c = new DishCategory();
            c.setMerchantId(merchantId); c.setName(categoryNames[i]); c.setSort(i + 1);
            core.categories().insert(c);
            catIds[i] = c.getId();
        }
        List<List<SeedDish>> menu = List.of(
            List.of(
                new SeedDish("白米饭", "东北大米现蒸", "主食", false, 0, new String[][]{{"小碗", "2.00"}, {"大碗", "3.00"}}),
                new SeedDish("担担面", "麻辣肉臊拌面", "辣,花生,面食", true, 50, new String[][]{{"标准", "12.00"}, {"加量", "16.00"}}),
                new SeedDish("蛋炒饭", "鸡蛋火腿炒饭", "主食", false, 0, new String[][]{{"标准", "14.00"}})
            ),
            List.of(
                new SeedDish("麻婆豆腐", "麻辣鲜香下饭神器", "辣,豆腐", false, 0, new String[][]{{"标准", "18.00"}, {"大份", "26.00"}}),
                new SeedDish("回锅肉", "蒜苗回锅肉", "辣,猪肉", true, 30, new String[][]{{"标准", "32.00"}}),
                new SeedDish("宫保鸡丁", "糊辣荔枝口", "辣,花生,鸡肉", false, 0, new String[][]{{"标准", "28.00"}, {"大份", "38.00"}}),
                new SeedDish("水煮鱼", "麻辣水煮鱼片", "辣,鱼", true, 20, new String[][]{{"标准", "48.00"}, {"大份", "68.00"}})
            ),
            List.of(
                new SeedDish("清炒时蔬", "当季青菜清炒", "清淡,蔬菜", false, 0, new String[][]{{"标准", "14.00"}}),
                new SeedDish("干煸四季豆", "干香微辣", "辣,蔬菜", false, 0, new String[][]{{"标准", "16.00"}}),
                new SeedDish("蒜蓉西兰花", "蒜香清爽", "清淡,蔬菜", true, 40, new String[][]{{"标准", "16.00"}})
            ),
            List.of(
                new SeedDish("番茄蛋汤", "酸甜开胃", "汤品,鸡蛋", false, 0, new String[][]{{"小份", "12.00"}, {"大份", "18.00"}}),
                new SeedDish("酸辣汤", "酸辣胡椒香", "辣,汤品", false, 0, new String[][]{{"标准", "14.00"}})
            ),
            List.of(
                new SeedDish("凉拌黄瓜", "蒜香爽口", "清淡,凉菜", false, 0, new String[][]{{"标准", "10.00"}}),
                new SeedDish("口水鸡", "红油麻辣鸡", "辣,鸡肉,凉菜", true, 25, new String[][]{{"标准", "26.00"}})
            )
        );
        for (int i = 0; i < menu.size(); i++) {
            for (SeedDish sd : menu.get(i)) {
                Dish d = new Dish();
                d.setMerchantId(merchantId); d.setCategoryId(catIds[i]);
                d.setName(sd.name()); d.setDescription(sd.desc()); d.setTags(sd.tags());
                d.setOnSale(true); d.setStockEnabled(sd.stockEnabled()); d.setStock(sd.stock());
                core.dishes().insert(d);
                for (String[] spec : sd.specs()) {
                    DishSpec s = new DishSpec();
                    s.setDishId(d.getId()); s.setName(spec[0]); s.setPrice(new BigDecimal(spec[1]));
                    core.specs().insert(s);
                }
            }
        }
    }
}
