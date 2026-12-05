-- Both fact tables are partitioned by month on trading_date. The loader creates each
-- month's partition before it loads that month, so widening the window needs no migration.
--
-- Time: trading_date + trading_period is EMI's own key, in NZ local time. A day has
-- 48 half-hour periods, but 46 when daylight saving starts and 50 when it ends, so
-- period_start_utc is computed from elapsed time, never as period x 30 minutes on a clock.

-- Final energy price: one row per grid node per trading period.
create table market.final_price (
    node_code        text        not null,  -- EMI PointOfConnection, e.g. HAY2201
    trading_date     date        not null,
    trading_period   smallint    not null check (trading_period between 1 and 50),
    period_start_utc timestamptz not null,
    price_nzd_mwh    numeric     not null,  -- can be negative
    source_file      text        not null,
    primary key (node_code, trading_date, trading_period)
) partition by range (trading_date);

create index final_price_time_idx on market.final_price (period_start_utc);

-- Metered generation: EMI publishes one wide row per plant per day (TP1..TP50);
-- here it is one row per plant per trading period. A plant can report on several
-- connection points and networks, so all three are part of the key.
create table market.generation (
    site_code        text        not null,
    poc_code         text        not null,
    nwk_code         text        not null,
    gen_code         text        not null,
    fuel_code        text        not null,  -- raw EMI code; spellings vary (Hydro/HYD), normalise in ref tables
    tech_code        text        not null,
    trading_date     date        not null,
    trading_period   smallint    not null check (trading_period between 1 and 50),
    period_start_utc timestamptz not null,
    kwh              numeric     not null,
    source_file      text        not null,
    primary key (poc_code, nwk_code, gen_code, trading_date, trading_period)
) partition by range (trading_date);

create index generation_time_idx on market.generation (period_start_utc);
