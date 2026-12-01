<script setup>
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { api, labels, duration, remaining, receivedAge, trafficLabel, km, session, dateTime, position } from './api'
const props=defineProps({trip:Object,couriers:{type:Array,default:()=>[]},readonly:Boolean,orderId:Number})
const emit=defineEmits(['updated','passport'])
const now=ref(performance.now()),busy=ref(false),error=ref(''),code=ref(''),incident=ref('BREAKDOWN'),replacement=ref('')
const admin=computed(()=>session.value?.role==='ADMIN'&&!props.readonly)
const controls=computed(()=>!props.readonly&&['ADMIN','COURIER'].includes(session.value?.role))
const current=computed(()=>props.trip?.stops?.[props.trip.stopIndex])
const road=computed(()=>props.trip?.legs?.[props.trip.stopIndex])
const left=computed(()=>remaining(props.trip,now.value))
const fresh=computed(()=>receivedAge(props.trip,now.value)<=5)
const delivery=computed(()=>props.orderId?props.trip.arrivals?.find(a=>a.orderId===props.orderId):null)
const closed=computed(()=>['COMPLETED','CANCELLED','TRANSFERRED'].includes(props.trip.status))
const delivered=computed(()=>props.orderId&&props.trip.stops.some(s=>s.orderId===props.orderId&&s.kind==='DROP'&&s.done))
const seconds=computed(()=>delivery.value?Math.max(0,delivery.value.seconds-(props.trip.status==='RUNNING'?Math.min(4,receivedAge(props.trip,now.value)):0)):left.value)
const routeSeconds=computed(()=>seconds.value*Math.max(1,Number(props.trip?.speed)||1))
const arrival=computed(()=>{const stamp=delivery.value?.estimatedArrival||props.trip?.estimatedArrival;return props.trip.status==='RUNNING'&&stamp&&fresh.value?dateTime(stamp):'—'})
const trafficDelay=computed(()=>road.value?.trafficStatus==='LIVE'&&road.value.trafficDelaySeconds>0?duration(road.value.trafficDelaySeconds):'')
const nextDeliveries=computed(()=>props.trip.arrivals?.filter(item=>!props.orderId||item.orderId===props.orderId)||[])
function navigationMode(){
  switch(props.trip?.transport){
    case 'WALKING_COURIER': return 'pd'
    case 'BICYCLE': return 'bc'
    default: return 'auto'
  }
}
function openNavigator(singleStop = null){
  const NAVIGATOR_SEND_FROM = true
  let origin = ''
  if (NAVIGATOR_SEND_FROM && props.trip) {
    const currentPos = position(props.trip, now.value)
    if (currentPos) origin = `${currentPos.latitude},${currentPos.longitude}`
  }

  let destinations = []

  if (singleStop) {
    const p = singleStop.point
    if (!p || !Number.isFinite(p.latitude) || !Number.isFinite(p.longitude)) return
    destinations.push(singleStop.title ? encodeURIComponent(singleStop.title) : `${p.latitude},${p.longitude}`)
  } else {
    const remaining = props.trip.stops
      .filter((s, idx) => !s.done && s.kind !== 'TRANSFER' && idx >= props.trip.stopIndex)
      .map(s => s.title ? encodeURIComponent(s.title) : (s.point ? `${s.point.latitude},${s.point.longitude}` : null))
      .filter(Boolean)

    if (!remaining.length) return
    destinations = remaining
  }

  const rtext = (origin ? origin + '~' : '~') + destinations.join('~')
  const url = `https://yandex.ru/maps/?rtext=${rtext}&rtt=${navigationMode()}`

  window.open(url, '_blank', 'noopener,noreferrer')
}
function canNavigate(stop){
  return controls.value&&stop&&stop.kind!=='TRANSFER'&&stop.point&&Number.isFinite(stop.point.latitude)&&Number.isFinite(stop.point.longitude)
}
async function action(path,body,method='POST'){if(busy.value)return;busy.value=true;error.value='';try{await api(path,{method,body:body===undefined?undefined:JSON.stringify(body)});code.value='';emit('updated')}catch(e){error.value=e.message}finally{busy.value=false}}
let timer;onMounted(()=>timer=setInterval(()=>now.value=performance.now(),250));onBeforeUnmount(()=>clearInterval(timer))
</script>
<template>
 <article v-if="trip" class="card trip-details" data-testid="trip-details">
  <div class="trip-person"><span class="driver-avatar">{{trip.courierName?.slice(0,1)}}</span><div><p class="eyebrow">{{(trip.shipmentCount||trip.orderIds.length)>1?'Совместный рейс':'Рейс'}} №{{trip.id}}</p><h3>{{trip.courierName}}</h3><p class="muted">{{trip.vehicleModel}} · {{trip.vehiclePlate}}</p></div><span :class="['status',trip.status.toLowerCase()]">{{delivered?'Ваш груз доставлен':labels[trip.status]}}</span></div>
  <div class="trip-clock" data-testid="trip-clock">
   <template v-if="delivered"><strong>Доставка завершена ✓</strong></template>
   <template v-else-if="delivery?.arrived"><strong>Курьер у получателя</strong></template>
   <template v-else-if="trip.status==='RUNNING'"><div><small>{{delivery?'Примерно до получателя':'До следующей точки'}}</small><strong>{{duration(routeSeconds)}}</strong></div><div v-if="trip.speed===1"><small>{{fresh?'Прибытие по расчёту':'Связь потеряна'}}</small><strong>{{arrival}}</strong></div><div v-else><small>Показ маршрута</small><strong>×{{trip.speed}}</strong></div></template>
   <template v-else><strong>{{trip.status==='WAITING_CODE'?'Ожидаем код получателя':trip.status==='PAUSED'?'Рейс приостановлен':labels[trip.status]}}</strong></template>
  </div>
  <p v-if="!fresh" class="message warning" role="status">Нет свежих координат. Карта и время остановлены на последнем полученном состоянии.</p>
  <div v-if="!delivered&&!closed&&current" class="next-stop-card">
    <span>{{current.kind==='PICKUP'?'СЛЕДУЮЩИЙ ЗАБОР':current.kind==='TRANSFER'?'ПЕРЕДАЧА ГРУЗА':'СЛЕДУЮЩИЙ ПОЛУЧАТЕЛЬ'}}</span>
    <b>{{current.title}}</b>
    <small v-if="delivery&&!delivery.arrived">{{delivery.waitingAhead?'Оценка без времени ожидания кодов на предыдущих остановках.':'Оценка по оставшемуся маршруту.'}}</small>
    <button v-if="canNavigate(current)" type="button" class="outline navigate-button" @click="openNavigator()">Открыть навигатор</button>
  </div>
  <p v-if="!delivered&&!closed&&road" class="traffic-note"><i :class="{'traffic-live':road.trafficStatus==='LIVE'}"></i><span>{{trafficLabel(road)}}<em v-if="trafficDelay"> · учтена задержка {{trafficDelay}}</em></span><small v-if="road.trafficUpdatedAt">обновлено {{new Date(road.trafficUpdatedAt).toLocaleTimeString('ru-RU',{hour:'2-digit',minute:'2-digit'})}}</small></p>
  <p v-if="trip.speed!==1" class="simulation-note">Тестовый режим ×{{trip.speed}}: карта движется быстрее, а время выше — расчётное по маршруту.</p>
  <p v-if="trip.incident" class="message warning">{{trip.incident.description}}</p>
  <p v-if="error" class="message error" role="alert">{{error}}</p>
  <template v-if="controls">
   <button v-if="trip.status==='PLANNED'" class="primary start-trip" :disabled="busy" @click="action(`/deliveries/api/trips/${trip.id}/start`)">Начать рейс →</button>
   <form v-if="trip.status==='WAITING_CODE'&&current?.kind==='DROP'" class="code-form" :data-order-id="current.orderId" @submit.prevent="action(`/deliveries/api/deliveries/${current.orderId}/confirm`,{code})"><label>Код от получателя<input v-model="code" required pattern="[0-9]{6}" maxlength="6" inputmode="numeric" placeholder="6 цифр" autocomplete="off"></label><button class="primary" :disabled="busy">Подтвердить получение</button></form>
  </template>
  <div class="stop-list-heading"><h4>Остановки</h4><span>{{trip.stops.filter(s=>s.done).length}} / {{trip.stops.length}}</span></div>
  <ol class="stops"><li v-for="(stop,index) in trip.stops" :key="index" :class="{done:stop.done,current:!closed&&index===trip.stopIndex}"><i>{{stop.done?'✓':index+1}}</i><div><b>{{stop.kind==='PICKUP'?'Забор груза':stop.kind==='TRANSFER'?'Передача':'Получение'}} <button v-if="stop.orderId" class="inline-link" @click="emit('passport',stop.orderId)">№{{stop.orderId}}</button></b><span>{{stop.title}}</span><button v-if="canNavigate(stop)&&!stop.done" type="button" class="navigate-small" @click="openNavigator(stop)">Навигатор</button></div></li></ol>
  <details v-if="nextDeliveries.length&&!delivered&&!closed" class="trip-disclosure"><summary>Оценка доставки по получателям</summary><div v-for="eta in nextDeliveries" :key="eta.stopIndex" class="delivery-eta-row"><b>Заказ №{{eta.orderId}}</b><span>{{eta.arrived?'На месте':trip.status==='PAUSED'?'Приостановлен':'≈ '+duration(eta.seconds*Math.max(1,trip.speed||1))}}</span></div><p class="muted">Прогноз без ожидания подтверждений на остановках. После каждого события пересчитывается.</p></details>
  <details v-if="(trip.shipmentCount||trip.orderIds.length)>1&&trip.separateMeters" class="trip-disclosure"><summary>Скидка за совместный рейс · {{trip.discountPercent}}%</summary><div class="pool-metrics"><span>Отдельные выезды <b>{{km(trip.separateMeters)}}</b></span><span>Общий маршрут <b>{{km(trip.sharedMeters)}}</b></span><span>Экономия пути <b>{{km(trip.savedMeters)}}</b></span></div><p class="muted">Расчёт сравнивает выезды выбранного курьера по одному с единым маршрутом. Скидка сохраняется при происшествиях.</p></details>
  <details v-if="admin&&!closed" class="trip-disclosure scenario-controls"><summary>Действия диспетчера</summary><template v-if="['RUNNING','PAUSED'].includes(trip.status)||trip.incident"><div v-if="!trip.incident&&trip.status==='RUNNING'" class="row wrap"><select v-model="incident" aria-label="Происшествие"><option value="BREAKDOWN">Поломка машины</option><option value="ROAD_CLOSURE">Перекрытие дороги</option><option value="COURIER_UNAVAILABLE">Курьер недоступен</option></select><button class="outline" :disabled="busy" @click="action(`/deliveries/api/trips/${trip.id}/incident`,{type:incident})">Сообщить о происшествии</button></div><template v-if="trip.incident&&!trip.rescueTripId"><button class="outline" :disabled="busy" @click="action(`/deliveries/api/trips/${trip.id}/resolve`)">Устранить происшествие</button><div v-if="trip.status==='PAUSED'" class="row wrap rescue-controls"><select v-model="replacement" aria-label="Резервный курьер"><option value="">Резервный курьер</option><option v-for="c in couriers.filter(c=>c.available&&!c.disabled&&c.id!==trip.courierId)" :key="c.id" :value="c.id">{{c.name}} · {{c.vehicleModel}}</option></select><button class="primary" :disabled="busy||!replacement" @click="action(`/deliveries/api/trips/${trip.id}/rescue`,{courierId:Number(replacement)})">Отправить помощь</button></div></template><p v-if="trip.rescueTripId" class="muted">Помощь в пути · рейс №{{trip.rescueTripId}}. Передача после прибытия.</p></template><label v-if="['PLANNED','RUNNING','PAUSED'].includes(trip.status)" class="inline-label">Режим проверки<select aria-label="Режим проверки" :value="trip.speed" :disabled="busy" @change="action(`/deliveries/api/trips/${trip.id}/speed?value=${$event.target.value}`,undefined,'PATCH')"><option :value="1">Обычное время</option><option :value="10">Тест ×10</option><option :value="60">Тест ×60</option><option :value="300">Тест ×300</option></select></label><p class="muted">Происшествия задаются вручную. Пробки загружаются отдельно из дорожного источника.</p></details>
 </article>
</template>