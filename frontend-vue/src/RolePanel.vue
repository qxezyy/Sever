<script setup>
import { computed,ref,watch,onMounted,onBeforeUnmount } from 'vue'
import { api,post,labels,money,km,duration,transportLabels,dateTime,polling } from './api'
import MapBoard from './MapBoard.vue'
import TripDetails from './TripDetails.vue'
import SupportPanel from './SupportPanel.vue'
import CourierProfile from './CourierProfile.vue'

const props=defineProps({user:Object})
const emit=defineEmits(['passport'])
const admin=computed(()=>props.user.role==='ADMIN')
const tab=ref('map'),orders=ref([]),trips=ref([]),couriers=ref([]),mine=ref(null),applications=ref([]),error=ref(''),notice=ref(''),loading=ref(false),lastUpdate=ref('')
const manualFocus=ref(false)
function selectTrip(id){manualFocus.value=true;focusId.value=id}
const focusId=ref(null),selectedIds=ref([]),courierId=ref(''),speed=ref(1),preview=ref(null),planning=ref(false),committing=ref(false),query=ref(''),statusFilter=ref(''),page=ref(1)
const focused=computed(()=>trips.value.find(t=>t.id===focusId.value))
const newOrders=computed(()=>orders.value.filter(o=>o.status==='CREATED'&&!o.tripId))
const filtered=computed(()=>orders.value.filter(o=>(!statusFilter.value||o.status===statusFilter.value)&&`${o.id} ${o.cargoType} ${o.fromAddress} ${o.toAddress}`.toLowerCase().includes(query.value.toLowerCase())).sort((a,b)=>b.id-a.id))
const pages=computed(()=>Math.max(1,Math.ceil(filtered.value.length/10)))
const visibleOrders=computed(()=>filtered.value.slice((page.value-1)*10,page.value*10))
const free=computed(()=>couriers.value.filter(c=>c.available&&!c.disabled))
const activeTrips=computed(()=>trips.value.filter(t=>['PLANNED','RUNNING','PAUSED','WAITING_CODE'].includes(t.status)))

async function load(){
  if(loading.value)return
  loading.value=true
  try{
    const data=await Promise.all([api('/deliveries/api/deliveries'),api('/deliveries/api/trips'),api('/couriers/api/couriers'),...(admin.value?[]:[api('/couriers/api/couriers/me')])])
    orders.value=data[0];trips.value=data[1];couriers.value=data[2]
    if(!admin.value){mine.value=data[3];if(!courierId.value)courierId.value=mine.value.id}
    const current=trips.value.find(t=>t.id===focusId.value)
    if(trips.value.length&&(!current||(!manualFocus.value&&!['PLANNED','RUNNING','PAUSED','WAITING_CODE'].includes(current.status)&&activeTrips.value.length)))focusId.value=(activeTrips.value[0]||trips.value[0]).id
    const validIds=selectedIds.value.filter(id=>newOrders.value.some(o=>o.id===id))
    if(validIds.length!==selectedIds.value.length)selectedIds.value=validIds
    lastUpdate.value=new Date().toLocaleTimeString('ru-RU')
    error.value=''
    if(page.value>pages.value)page.value=pages.value
  }catch(e){error.value=e.message}
  finally{loading.value=false}
}
watch([selectedIds,courierId,speed],()=>preview.value=null,{deep:true})
watch([query,statusFilter],()=>page.value=1)
function select(order){selectedIds.value=[order.id];tab.value='plan';preview.value=null}
async function plan(){planning.value=true;error.value='';preview.value=null;try{preview.value={...await post('/deliveries/api/trips/preview',{orderIds:selectedIds.value,courierId:Number(courierId.value),speed:Number(speed.value)}),id:0}}catch(e){error.value=e.message}finally{planning.value=false}}
async function create(){if(!preview.value||committing.value)return;committing.value=true;error.value='';try{const trip=await post('/deliveries/api/trips',{orderIds:selectedIds.value,courierId:Number(courierId.value),speed:Number(speed.value)});preview.value=null;selectedIds.value=[];manualFocus.value=false;focusId.value=trip.id;notice.value=`Рейс №${trip.id} создан. Нажмите «Начать рейс».`;tab.value='map';await load()}catch(e){error.value=e.message}finally{committing.value=false}}
async function availability(c){try{await api(`/couriers/api/couriers/${c.id}/availability?value=${!c.available}`,{method:'PATCH'});await load()}catch(e){error.value=e.message}}
async function loadApplications(){try{applications.value=await api('/couriers/api/applications')}catch(e){error.value=e.message}}
watch(tab,value=>{if(value==='applications')loadApplications()})
async function review(a,approved){try{await post(`/couriers/api/applications/${a.id}/review`,{approved,comment:approved?'Доступ к сменам открыт':'Уточните данные и подайте заявку повторно'});await loadApplications();await load()}catch(e){error.value=e.message}}
let stop;onMounted(()=>stop=polling(load));onBeforeUnmount(()=>stop?.())
</script>

<template>
<section class="page workspace">
  <header class="section-heading">
    <div>
      <p class="eyebrow">{{admin?'Диспетчерская':'Кабинет курьера'}} · {{user.name}}</p>
      <h2>{{admin?'Всё движение — на карте':'Ваша рабочая смена'}}</h2>
      <p>{{activeTrips.length}} активных рейсов · {{newOrders.length}} новых грузов <span v-if="lastUpdate">· обновлено {{lastUpdate}}</span></p>
    </div>
    <button class="outline" :disabled="loading" @click="load">↻ Обновить</button>
  </header>

  <nav class="tabs">
    <button :class="{active:tab==='map'}" @click="tab='map'">{{admin?'Карта и рейсы':'Мой рейс'}}</button>
    <button v-if="admin" :class="{active:tab==='orders'}" @click="tab='orders'">Заказы</button>
    <button :class="{active:tab==='plan'}" @click="tab='plan'">{{admin?'Попутные грузы':'Взять заказ'}}</button>
    <button :class="{active:tab==='fleet'}" @click="tab='fleet'">{{admin?'Автопарк':'Мой профиль'}}</button>
    <button :class="{active:tab==='support'}" @click="tab='support'">Поддержка</button>
    <button v-if="admin" :class="{active:tab==='applications'}" @click="tab='applications'">Заявки курьеров</button>
  </nav>

  <p v-if="error" class="message error" role="alert">{{error}}</p>
  <p v-if="notice" class="message success">{{notice}}</p>

  <template v-if="tab==='map'">
    <div class="operations-layout">
      <div>
        <MapBoard :orders="orders" :couriers="admin?couriers:couriers.filter(c=>c.id===mine?.id)" :trips="trips" :focus-trip-id="focusId" @focus-trip="selectTrip"/>
        <div class="trip-selector">
          <button v-for="t in trips" :key="t.id" :class="['trip-pill',{selected:t.id===focusId}]" @click="selectTrip(t.id)">
            <b>Рейс №{{t.id}}</b><span>{{t.courierName}}</span><small>{{labels[t.status]}}</small>
          </button>
          <article v-if="!trips.length" class="card"><h3>Рейсов пока нет</h3><p>{{admin?'Выберите грузы и создайте первый маршрут.':'Выберите свободный заказ, возьмите его в рейс и начните движение.'}}</p><button class="primary" @click="tab='plan'">{{admin?'Создать рейс':'Взять заказ'}}</button></article>
        </div>
      </div>
      <TripDetails v-if="focused" :key="focused.id" :trip="focused" :couriers="couriers" @updated="load" @passport="emit('passport',$event)"/>
      <article v-else class="card"><h3>Транспорт на линии</h3><p>Нажмите на машину, чтобы узнать её состояние. После создания рейса здесь появятся остановки и время прибытия.</p><button class="primary" @click="tab='plan'">{{admin?'Сформировать рейс':'Взять заказ'}}</button></article>
    </div>
  </template>

  <template v-else-if="tab==='orders'">
    <div class="filters">
      <input v-model="query" placeholder="Поиск по номеру, грузу, адресу" aria-label="Поиск заказов">
      <select v-model="statusFilter" aria-label="Статус заказа"><option value="">Все статусы</option><option v-for="s in ['CREATED','ACCEPTED','IN_TRANSIT','DELIVERED','CANCELLED']" :key="s" :value="s">{{labels[s]}}</option></select>
    </div>
    <div class="card table-scroll">
      <table>
        <thead><tr><th>Заказ</th><th>Маршрут</th><th>Груз</th><th>Статус</th><th>Стоимость</th><th>Действия</th></tr></thead>
        <tbody>
          <tr v-for="o in visibleOrders" :key="o.id">
            <td>№{{o.id}}</td>
            <td>{{o.fromAddress}}<br><span class="muted">→ {{o.toAddress}}</span></td>
            <td>{{o.cargoType}}<br>{{o.weightKg}} кг</td>
            <td><span :class="['status',o.status.toLowerCase()]">{{labels[o.status]}}</span></td>
            <td>{{money(o.price)}}</td>
            <td>
              <button class="text-button" @click="emit('passport',o.id)">Паспорт / QR</button>
              <button v-if="o.status==='CREATED'" class="outline small" @click="select(o)">В рейс</button>
              <button v-else-if="o.tripId" class="text-button" @click="selectTrip(o.tripId);tab='map'">Маршрут</button>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-if="!filtered.length" class="empty">Заказы не найдены.</p>
    </div>
    <div class="pagination"><button class="outline" :disabled="page<=1" @click="page--">←</button><span>{{page}} / {{pages}} · {{filtered.length}} заказов</span><button class="outline" :disabled="page>=pages" @click="page++">→</button></div>
  </template>

  <template v-else-if="tab==='plan'">
    <div class="section-heading"><div><h3>{{admin?'Один рейс для попутных грузов':'Свободные заказы'}}</h3><p>{{admin?'Выберите до 6 заказов. Проверим направление, вес, габариты и экономию пути.':'Выберите подходящий заказ, проверьте маршрут, затем создайте и начните свой рейс.'}}</p></div></div>
    <div class="planning-layout">
      <article class="card">
          <h3>{{admin?'Грузы к отправке':'Доступные заказы'}}</h3>
        <label v-for="o in newOrders" :key="o.id" class="pool-order">
          <input v-model="selectedIds" type="checkbox" :value="o.id">
          <span><b>№{{o.id}} · {{o.cargoType}} · {{o.weightKg}} кг</b><small>{{o.fromAddress}} → {{o.toAddress}}</small></span>
        </label>
        <p v-if="!newOrders.length" class="muted">Свободных грузов нет.</p>
        <label>Курьер<select aria-label="Курьер" v-model="courierId" :disabled="!admin"><option value="">Выберите свободного курьера</option><option v-for="c in admin?free:couriers.filter(c=>c.id===mine?.id)" :key="c.id" :value="c.id">{{c.name}} · {{c.vehicleModel}} · до {{c.capacityKg}} кг</option></select></label>
        <label>Режим движения<select aria-label="Режим движения" v-model.number="speed"><option :value="1">Обычное время</option><option :value="10">Тест ×10</option><option :value="60">Тест ×60</option><option :value="300">Тест ×300</option></select></label>
          <button class="primary" :disabled="planning||!selectedIds.length||!courierId" @click="plan">{{planning?'Проверяем маршрут…':admin?'Сравнить маршруты':'Проверить маршрут'}}</button>
      </article>
      <article class="card">
        <template v-if="preview">
          <h3>Маршрут готов</h3>
          <div class="pool-metrics">
            <span>Отдельными рейсами <b>{{km(preview.separateMeters)}}</b></span>
            <span>Общим рейсом <b>{{km(preview.sharedMeters)}}</b></span>
            <span>Сокращение пути <b>{{km(preview.savedMeters)}}</b></span>
            <span>Скидка каждому <b>{{preview.discountPercent}}%</b></span>
          </div>
          <p class="muted">{{preview.stops.length}} остановки · время движения {{duration(preview.legs.reduce((sum,l)=>sum+l.durationSeconds,0))}} без ожидания получателей</p>
          <MapBoard :trips="[preview]" :focus-trip-id="0" compact/>
           <button class="primary" :disabled="committing" @click="create">{{committing?'Создаём…':admin?'Создать рейс':'Взять заказ в рейс'}}</button>
        </template>
        <template v-else>
          <div class="empty planning-empty"><span class="route-symbol">↗</span><h3>Сравним путь до назначения</h3><p>После расчёта увидите все остановки, расстояние и скидку. Вместимость проверяется по сумме грузов.</p></div>
        </template>
      </article>
    </div>
  </template>

  <template v-else-if="tab==='fleet'">
    <CourierProfile v-if="!admin && mine" :courier="mine" @updated="load"/>
    <div v-else class="fleet-grid">
      <article v-for="c in couriers" :key="c.id" class="card">
        <div class="row between">
          <span class="driver-avatar">{{c.name?.slice(0,1)}}</span>
          <span class="status">{{c.disabled?'Не на линии':c.activeTripId?'На задании':c.available?'Свободен':'Смена закрыта'}}</span>
        </div>
        <h3>{{c.name}} {{c.lastName}}</h3>
        <p v-if="c.bio" class="muted" style="margin-bottom:6px">{{c.bio}}</p>
        <p>{{c.vehicleModel}} · {{c.vehiclePlate}}</p>
        <dl class="facts">
          <div><dt>Телефон</dt><dd>{{c.phone}}</dd></div>
          <div><dt>Транспорт</dt><dd>{{transportLabels[c.transport]}}</dd></div>
          <div><dt>Вместимость</dt><dd>{{c.capacityKg}} кг · {{c.volumeM3}} м³</dd></div>
          <div><dt>Город</dt><dd>{{c.city}}</dd></div>
          <div v-if="c.joinedAt"><dt>В команде</dt><dd>{{dateTime(c.joinedAt)}}</dd></div>
        </dl>
        <button class="outline" :disabled="!!c.activeTripId" @click="availability(c)">{{c.available?'Закрыть смену':'Вернуть на линию'}}</button>
      </article>
    </div>
  </template>

  <SupportPanel v-else-if="tab==='support'"/>

  <template v-else-if="tab==='applications'">
    <div class="fleet-grid">
      <article v-for="a in applications" :key="a.id" class="card">
        <h3>{{a.fullName}}</h3>
        <span class="status">{{a.status==='PENDING'?'Ожидает проверки':a.status==='APPROVED'?'Одобрена':'Отклонена'}}</span>
        <p>{{a.phone}} · {{a.city}}</p>
        <p>{{transportLabels[a.transport]}} · {{a.vehicleModel}} · {{a.plate}}</p>
        <small>{{dateTime(a.createdAt)}}</small>
        <div v-if="a.status==='PENDING'" class="row wrap"><button class="primary" @click="review(a,true)">Одобрить</button><button class="outline" @click="review(a,false)">Отклонить</button></div>
        <p>{{a.reviewComment}}</p>
      </article>
      <p v-if="!applications.length" class="card empty">Новых заявок нет.</p>
    </div>
  </template>
</section>
</template>
