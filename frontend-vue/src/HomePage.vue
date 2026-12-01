<script setup>
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import { api, duration, km, polling, transportLabels } from './api'
import MapBoard from './MapBoard.vue'
import carPhoto from './assets/transport-car.png'
import truckPhoto from './assets/transport-truck.png'
import bicyclePhoto from './assets/transport-bicycle.png'
import walkingPhoto from './assets/transport-walking.png'
const emit = defineEmits(['order', 'account', 'apply'])
const vehiclePhotos = { CAR: carPhoto, TRUCK: truckPhoto, BICYCLE: bicyclePhoto, WALKING_COURIER: walkingPhoto }
const overview = ref(null), fleet = ref([]), road = ref(null), unavailable = ref(false)
const vehicles = computed(() => ['CAR', 'TRUCK', 'BICYCLE', 'WALKING_COURIER'].map(type => {
  const list = fleet.value.filter(item => item.transport === type)
  return { type, count: list.length, available: list.filter(item => item.available).length,
    capacity: Math.max(0, ...list.map(item => item.capacityKg)) }
}))
const available = computed(() => fleet.value.filter(item => item.available).length)
async function load() {
  const results = await Promise.allSettled([api('/deliveries/api/public/overview'), api('/couriers/api/public/fleet')])
  if (results[0].status === 'fulfilled') overview.value = results[0].value
  if (results[1].status === 'fulfilled') fleet.value = results[1].value
  unavailable.value = results.some(item => item.status === 'rejected')
}
let stop
onMounted(() => { stop = polling(load, 15000); api('/deliveries/api/public/city-route').then(value => road.value = value).catch(() => {}) })
onBeforeUnmount(() => stop?.())
</script>
<template>
  <div class="home-page">
    <section class="landing-hero">
      <div class="landing-copy">
        <p class="eyebrow">СЕВЕР · ДОСТАВКА ПО ВАШЕМУ МАРШРУТУ</p>
        <h1>От двери.<br>До двери.<br><em>Под контролем.</em></h1>
        <p class="landing-lead">Посылка, велосипед или целый переезд — подберём транспорт, объединим попутные грузы и покажем путь до получателя.</p>
        <div class="row wrap"><button class="primary" @click="emit('order')">Рассчитать доставку ↗</button><button class="outline" @click="emit('account')">Отследить отправление</button></div>
        <div class="hero-proof"><span>✓ Цена до отправки</span><span>✓ Получение по коду</span><span>✓ История по QR</span></div>
        <div class="landing-statline">
          <div><b>{{overview ? overview.delivered : '—'}}</b><span>завершённых доставок</span></div>
          <div><b>{{fleet.length ? available : '—'}}</b><span>курьеров свободно сейчас</span></div>
          <div><b>{{overview?.reviewCount ? Number(overview.rating).toFixed(1) + ' ★' : '— ★'}}</b><span>{{overview?.reviewCount ? overview.reviewCount + ' оценок клиентов' : 'ждём первых оценок'}}</span></div>
        </div>
      </div>
      <div class="landing-map-card">
        <div class="landing-map-heading"><span><i class="live-dot"></i>Город начинается с маршрута</span><span>МОСКВА</span></div>
        <MapBoard :road="road" :focus-order="{id:-100, fromAddress:'Тверская улица, 7',toAddress:'Лесная улица, 5',fromLatitude:55.7611,fromLongitude:37.613,toLatitude:55.777,toLongitude:37.5882}" title="Тверская → Лесная" />
        <div class="landing-route"><div><small>ГОРОДСКОЙ МАРШРУТ</small><strong>Тверская → Лесная</strong><span>Подберите такой же удобный путь для своего груза</span></div><div><b>{{road ? km(road.distanceMeters) : 'Москва'}}</b><small>{{road ? '≈ ' + duration(road.durationSeconds) + ' по дороге' : 'Доставка по городу'}}</small></div></div>
      </div>
    </section>
    <div class="service-ribbon"><span>Посылки и документы</span><span>Попутные грузы</span><span>Переезды и крупные вещи</span><span>Паспорт отправления</span></div>
    <section class="landing-section" id="transport">
      <div class="landing-section-head"><div><p class="eyebrow">ОТ КОНВЕРТА ДО ПЕРЕЕЗДА</p><h2>Для каждого груза<br>свой транспорт.</h2></div><p>Вместимость проверяем перед рейсом.<br>Курьер получает адреса в нужном порядке.</p></div>
      <div class="vehicle-grid"><article v-for="vehicle in vehicles" :key="vehicle.type" class="vehicle-card"><div class="row between"><span class="vehicle-type">{{transportLabels[vehicle.type]}}</span><span class="vehicle-count">{{vehicle.count ? vehicle.available + ' на линии' : 'Под заказ'}}</span></div><img class="vehicle-photo" :src="vehiclePhotos[vehicle.type]" :alt="transportLabels[vehicle.type] + ' для доставки'" loading="lazy"><h3>{{vehicle.type==='CAR'?'Легко по городу':vehicle.type==='TRUCK'?'Больше возможностей':vehicle.type==='BICYCLE'?'Быстро налегке':'Лично в руки'}}</h3><p>{{vehicle.type==='CAR'?'Посылки, покупки, небольшая техника':vehicle.type==='TRUCK'?'Мебель, оборудование и объёмные грузы':vehicle.type==='BICYCLE'?'Небольшие отправления по району':'Документы и компактные посылки'}}</p><div class="row between"><b>До {{vehicle.capacity || ({CAR:100,TRUCK:1500,BICYCLE:15,WALKING_COURIER:5})[vehicle.type]}} кг</b><button class="text-button" @click="emit('order')">Рассчитать ↗</button></div></article></div>
      <p v-if="unavailable" class="muted landing-api-note">Сведения о доступном транспорте временно не обновляются. Повторим запрос автоматически.</p>
    </section>
    <section class="landing-section journey-section">
      <div class="journey-intro"><p class="eyebrow">БЕЗ ЛИШНИХ ЗВОНКОВ</p><h2>Вы знаете,<br>что происходит.</h2><p>Один заказ связывает отправителя, диспетчера и курьера. У каждого свой кабинет, а маршрут и статусы общие.</p><button class="primary" @click="emit('order')">Оформить отправление →</button></div>
      <div class="journey-steps"><article><span>01</span><div><h3>Укажите груз и адреса</h3><p>Выберите точки на карте или найдите адрес. Сразу увидите стоимость, расстояние и подходящий транспорт.</p></div></article><article><span>02</span><div><h3>Следите за дорогой</h3><p>Крупная карта, ближайшая остановка и примерное время до получателя. При изменениях информация обновится.</p></div></article><article><span>03</span><div><h3>Подтвердите получение</h3><p>Одноразовый код завершает доставку. Фотографии и история остаются в паспорте посылки.</p></div></article></div>
    </section>
    <section class="landing-section benefits-section"><div class="landing-section-head"><div><p class="eyebrow">В ДОРОГЕ ЕСТЬ ПЛАН</p><h2>Больше, чем точка на карте.</h2></div></div><div class="benefit-grid"><article><span class="benefit-icon">↗↗</span><h3>Вместе выгоднее</h3><p>Объединяйте отправления по пути. Перед выездом видны остановки, экономия расстояния и скидка.</p></article><article><span class="benefit-icon">↻</span><h3>Помощь рядом</h3><p>Если машина остановилась, диспетчер может направить резервного курьера. Передача груза фиксируется в истории.</p></article><article><span class="benefit-icon">▦</span><h3>Вся история в паспорте</h3><p>QR-код открывает маршрут, фотографии и события. Секретный код получателя остаётся в личном кабинете.</p></article></div></section>
    <section class="landing-section reviews-section"><div class="landing-section-head"><div><p class="eyebrow">ОПЫТ ПОЛУЧАТЕЛЕЙ</p><h2>Хорошая доставка<br>заслуживает оценки.</h2></div><div class="rating-summary"><strong>{{overview?.reviewCount ? Number(overview.rating).toFixed(1) : '—'}} <span>★</span></strong><p>{{overview?.reviewCount ? 'На основе ' + overview.reviewCount + ' оценок после доставки' : 'Пока нет оценок. Их можно оставить после получения груза.'}}</p></div></div><div v-if="overview?.reviews?.length" class="reviews-grid"><article v-for="(review,index) in overview.reviews" :key="index" class="review-tile"><span class="review-stars">{{'★'.repeat(review.rating)}}{{'☆'.repeat(5-review.rating)}}</span><p>{{review.comment || 'Оценка доставки без комментария'}}</p><small>{{review.author}} · подтверждённая доставка</small></article></div><div v-else class="review-empty"><span>☆ ☆ ☆ ☆ ☆</span><p>Первый отзыв может быть вашим.<br><small>Здесь появляются только оценки выполненных заказов.</small></p><button class="outline" @click="emit('account')">Мои доставки →</button></div></section>
    <section class="landing-cta"><div><p class="eyebrow">СЕВЕР РЯДОМ</p><h2>Есть что отправить?</h2><p>Начните с адреса. Остальное соберём в один маршрут.</p></div><button class="primary" @click="emit('order')">Рассчитать доставку ↗</button><a href="#transport">Посмотреть транспорт ↑</a></section>
  </div>
</template>
