-- Store the actual signed change, including partial deductions down to zero XP.
-- The daily allowance query deliberately counts positive awards only.
ALTER TABLE rewards DROP CONSTRAINT rewards_gained_experience_check;
ALTER TABLE rewards ADD CONSTRAINT rewards_gained_experience_check
    CHECK (gained_experience BETWEEN -100 AND 100);
