-- Default system categories (global categories have user_id IS NULL)
INSERT INTO categories (user_id, category_name, color_code, is_active)
SELECT NULL, 'Work', '#2459A6', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND category_name = 'Work');

INSERT INTO categories (user_id, category_name, color_code, is_active)
SELECT NULL, 'Study & Research', '#0EA5E9', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND category_name = 'Study & Research');

INSERT INTO categories (user_id, category_name, color_code, is_active)
SELECT NULL, 'Personal', '#16A34A', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND category_name = 'Personal');

INSERT INTO categories (user_id, category_name, color_code, is_active)
SELECT NULL, 'Health & Fitness', '#F59E0B', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND category_name = 'Health & Fitness');

INSERT INTO categories (user_id, category_name, color_code, is_active)
SELECT NULL, 'Meetings', '#8B5CF6', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND category_name = 'Meetings');

INSERT INTO categories (user_id, category_name, color_code, is_active)
SELECT NULL, 'Travel & Break', '#64748B', TRUE
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE user_id IS NULL AND category_name = 'Travel & Break');
