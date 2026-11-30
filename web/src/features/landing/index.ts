// Cổng công khai của feature landing (trang giới thiệu + nội dung trang chủ).
export { default as LandingLayout } from './LandingLayout'
export { default as SiteNav } from './components/SiteNav'
export { DateStrip, SessionTiles } from './components/BookingPickers'
export { bookingApi, contentApi, DEFAULT_HOMEPAGE, LIMITS, withDefaults } from './api'
export type { BookingDoctor, BookingShift } from './api'
export type { BookingContent, BookingStat, PublicDoctor, FeatureIcon, HomepageContent, ImageSection, IntroContent } from './api'
export { FEATURE_ICONS } from './components/FeatureIcon'
export { useDesignationFee, vnd } from './useDesignationFee'
