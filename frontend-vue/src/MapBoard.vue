<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { api, elapsed, labels, position, positionAtElapsed, receivedAge, trafficLabel } from './api'
const props = defineProps({ orders:{type:Array,default:()=>[]}, couriers:{type:Array,default:()=>[]}, trips:{type:Array,default:()=>[]}, focusTripId:[Number,String], focusOrder:Object, road:Object, pickMode:String, compact:Boolean, title:String })
const emit = defineEmits(['pick','focus-trip'])
const element = ref(), tilesFailed = ref(false), selectedId = ref(null), following = ref(false), expanded = ref(false), showTraffic = ref(true), clock = ref(performance.now())
let map, tiles, routes, stops, fallbackRoads, frame, observer, timer, stopped = false, drawn = '', fitted = '', lastFollow = 0, liveRoute = null
const cars = new Map()
const activeTrip = computed(() => props.trips.find(t => String(t.id) === String(props.focusTripId ?? selectedId.value)) || props.trips.find(t => t.orderIds.includes(props.focusOrder?.id) && !['CANCELLED','TRANSFERRED'].includes(t.status)) || null)
const inProgress = computed(() => activeTrip.value && ['PLANNED','RUNNING','PAUSED','WAITING_CODE'].includes(activeTrip.value.status))
const currentRoad = computed(() => activeTrip.value?.legs?.[activeTrip.value.stopIndex] || props.road)
const synced = computed(() => !activeTrip.value || receivedAge(activeTrip.value, clock.value) <= 5)
const title = computed(() => props.pickMode ? (props.pickMode === 'from' ? 'Выберите точку отправления' : 'Выберите точку получения') : props.title || (activeTrip.value ? 'Рейс №' + activeTrip.value.id + ' · ' + labels[activeTrip.value.status] : props.focusOrder ? 'Маршрут отправления' : 'Транспорт на карте'))
const trafficText = computed(() => trafficLabel(currentRoad.value))
function valid(p) { return p && Number.isFinite(p.latitude) && Number.isFinite(p.longitude) && Math.abs(p.latitude) <= 90 && Math.abs(p.longitude) <= 180 }
function pin(color,text) { return L.divIcon({className:'map-pin-wrap',html:`<span class="map-pin" style="background:${color}">${text}</span>`,iconSize:[30,30],iconAnchor:[15,15]}) }
function popup(title, text) { const box=document.createElement('div'), head=document.createElement('strong'), body=document.createElement('span');head.textContent=title;body.textContent=text;box.append(head,document.createElement('br'),body);return box }
function carIcon(transport, focused) {
 const body = transport === 'TRUCK'
   ? '<rect x="6" y="3" width="18" height="10" rx="3" fill="#143d7a"/><rect x="9" y="4" width="12" height="5" rx="1" fill="#c5e5fb"/><rect x="6" y="13" width="18" height="29" rx="3" fill="#2870ed"/>'
   : '<rect x="6" y="3" width="18" height="39" rx="6" fill="#2870ed"/><path d="M9 12L11 8h8l2 4v6H9z" fill="#c5e5fb"/><rect x="9" y="25" width="12" height="10" rx="2" fill="#143d7a"/>'
 const svg = ['WALKING_COURIER','BICYCLE'].includes(transport) ? `<span class="courier-symbol">${transport==='BICYCLE'?'🚲':'🚶'}</span>` : `<svg viewBox="0 0 30 46" width="26" height="40" aria-label="Транспорт"><rect x="2" y="9" width="5" height="9" rx="2" fill="#192d43"/><rect x="23" y="9" width="5" height="9" rx="2" fill="#192d43"/><rect x="2" y="29" width="5" height="9" rx="2" fill="#192d43"/><rect x="23" y="29" width="5" height="9" rx="2" fill="#192d43"/>${body}</svg>`
 return L.divIcon({className:'car-marker' + (focused?' focused-car':''),html:'<div class="car-heading">'+svg+'</div>',iconSize:[36,46],iconAnchor:[18,23]})
}
function fit() {
 if (!map) return
 const bounds=L.latLngBounds([])
 routes.eachLayer(layer=>{if(layer.getBounds)bounds.extend(layer.getBounds())})
 stops.eachLayer(layer=>{if(layer.getLatLng)bounds.extend(layer.getLatLng())})
 const selected=activeTrip.value && cars.get(String(activeTrip.value.courierId))
 if (selected) bounds.extend(selected.marker.getLatLng())
 if (!bounds.isValid()) cars.forEach(item=>bounds.extend(item.marker.getLatLng()))
 if (bounds.isValid()) map.fitBounds(bounds,{paddingTopLeft:[42,74],paddingBottomRight:[52,tilesFailed.value?140:100],maxZoom:15,animate:false})
 else map.setView([55.766,37.608],13)
}
function render() {
 if (!map) return
 const trip=activeTrip.value
 const signature=JSON.stringify([trip?.id,trip?.stopIndex,trip?.legs?.map(r=>[r.points,r.trafficStatus,r.trafficUpdatedAt]),trip?.stops,trip?.incident,props.road,props.focusOrder?.id,props.focusOrder?.fromLatitude,props.focusOrder?.fromLongitude,props.focusOrder?.toLatitude,props.focusOrder?.toLongitude,showTraffic.value])
 if (signature!==drawn) {
  drawn=signature;routes.clearLayers();stops.clearLayers()
  const roads=trip?trip.legs:props.road?[props.road]:[]
  liveRoute=null
  roads.forEach((road,index)=>{
   // A completed part of the route must not remain painted behind the car.
   // Only the remaining road is visible, and its first point follows the marker.
   if(trip && index<trip.stopIndex)return
   const points=road.points.filter(valid).map(p=>[p.latitude,p.longitude]);if(points.length<2)return
   const current=!trip || index===trip.stopIndex
   const line=L.polyline(points,{color:current?'#2169ed':'#8caee8',weight:current?6:4,opacity:.92,lineCap:'round'}).addTo(routes)
   if(trip&&current&&inProgress.value)liveRoute={tripId:trip.id,stopIndex:trip.stopIndex,road,line}
   if(showTraffic.value&&road.trafficStatus==='LIVE') {
    for(const section of road.trafficSections||[]) { const points=section.points.filter(valid).map(p=>[p.latitude,p.longitude]);if(points.length>1)L.polyline(points,{color:section.delaySeconds>=120?'#d55050':'#eea343',weight:7,opacity:.95}).addTo(routes).bindPopup(popup('Дорожная ситуация · TomTom',section.category==='JAM'?'Затор на участке':'Дорожные работы или ограничение')) }
   }
  })
  if (trip) {
   trip.stops.forEach((stop,index)=>{if(valid(stop.point))L.marker([stop.point.latitude,stop.point.longitude],{icon:pin(stop.done?'#36a285':stop.kind==='PICKUP'?'#17364b':'#ec8358',String(index+1))}).addTo(stops).bindPopup(popup(`${index+1}. ${stop.kind==='PICKUP'?'Забор груза':stop.kind==='TRANSFER'?'Передача':'Получение'}${stop.orderId?' · №'+stop.orderId:''}`,stop.title))})
   if(valid(trip.incident?.point)&&!trip.incident.resolvedAt)L.marker([trip.incident.point.latitude,trip.incident.point.longitude],{icon:pin('#cf4a4a','!')}).addTo(stops).bindPopup(popup('Происшествие',trip.incident.description))
  } else if (props.focusOrder) {
   for (const field of ['from','to']) { const order=props.focusOrder,p={latitude:order[field+'Latitude'],longitude:order[field+'Longitude']};if(valid(p))L.marker([p.latitude,p.longitude],{icon:pin(field==='from'?'#17364b':'#ec8358',field==='from'?'А':'Б')}).addTo(stops).bindPopup(popup(field==='from'?'Отправление':'Получение',order[field+'Address']||'Точка на карте')) }
  }
 }
 // Free vehicles are not route markers. Show a vehicle only while its trip is active;
 // otherwise a completed delivery leaves a misleading car icon at the final stop.
 const wanted=new Map()
 props.trips.filter(t=>['PLANNED','RUNNING','PAUSED','WAITING_CODE'].includes(t.status)).forEach(t=>wanted.set(String(t.courierId),{courier:props.couriers.find(c=>c.id===t.courierId),trip:t}))
 wanted.forEach((item,key)=>{
  const point=item.trip?position(item.trip):item.courier
  if(!valid(point)){wanted.delete(key);return}
  const focused=item.trip?.id===trip?.id, transport=item.trip?.transport||item.courier?.transport||'CAR'
  let entry=cars.get(key)
  if(!entry){const marker=L.marker([point.latitude,point.longitude],{icon:carIcon(transport,focused),zIndexOffset:focused?1100:900,keyboard:true}).addTo(map);entry={marker,transport,focused};cars.set(key,entry);marker.on('click',()=>{const current=cars.get(key);if(current?.trip){selectedId.value=current.trip.id;emit('focus-trip',current.trip.id);nextTick(()=>{render();fit()})}})}
  if(entry.transport!==transport||entry.focused!==focused){entry.marker.setIcon(carIcon(transport,focused));entry.transport=transport;entry.focused=focused}
  Object.assign(entry,item)
  const c=item.courier,t=item.trip,content=popup(t?.courierName||c?.name||'Курьер',t?`Рейс №${t.id} · ${labels[t.status]} · ${t.vehicleModel||''}`:`${c?.vehicleModel||''} · ${c?.disabled?'Не на линии':c?.available?'Свободен':'На задании'}`)
  if(entry.marker.getPopup())entry.marker.setPopupContent(content);else entry.marker.bindPopup(content)
 })
 cars.forEach((item,key)=>{if(!wanted.has(key)){item.marker.remove();cars.delete(key)}})
 const focusKey=String(trip?.id??props.focusOrder?.id??'fleet')
 if(focusKey!==fitted&&(cars.size||routes.getLayers().length||stops.getLayers().length)){fit();fitted=focusKey}
}
function trimRouteBehindMarker(item, point, progress) {
 const live=liveRoute, road=item.trip?.legs?.[item.trip.stopIndex]
 if(!live||!road||live.tripId!==item.trip.id||live.stopIndex!==item.trip.stopIndex||live.road!==road||!road.meters?.length)return
 const target=Math.min(road.durationSeconds,Math.max(0,progress))/road.durationSeconds*road.distanceMeters
 let index=0;while(index<road.meters.length&&road.meters[index]<target)index++
 const remaining=[[point.latitude,point.longitude],...road.points.slice(Math.min(index,road.points.length-1)).filter(valid).map(p=>[p.latitude,p.longitude])]
 if(remaining.length>1)live.line.setLatLngs(remaining)
}
function followWhenNeeded(point) {
 if (!map || !valid(point)) return
 // Continuous panTo made the map shake while a courier was followed. Keep the
 // courier inside a comfortable central area and only pan at its edges.
 const screen = map.latLngToContainerPoint([point.latitude, point.longitude]), size = map.getSize()
 const paddingX = Math.max(90, size.x * .24), paddingY = Math.max(90, size.y * .24)
 if (screen.x < paddingX || screen.x > size.x - paddingX || screen.y < paddingY || screen.y > size.y - paddingY) {
  map.panTo([point.latitude, point.longitude], { animate: true, duration: .35, easeLinearity: .25 })
 }
}
function animate(now) {
 if(stopped)return
 cars.forEach(item=>{
  // Keep a monotonic client progress value between server snapshots. A delayed
  // response can otherwise pull the icon backwards and make the ride look jerky.
  const rawProgress=item.trip?elapsed(item.trip,now):0, tripKey=item.trip?`${item.trip.id}:${item.trip.stopIndex}`:''
  let progress=rawProgress
  if(item.trip){
   if(item.progressKey!==tripKey) { item.progressKey=tripKey; item.lastProgress=rawProgress }
   else item.lastProgress=Math.max(Number.isFinite(item.lastProgress)?item.lastProgress:0,rawProgress)
   progress=item.lastProgress
  }
  const point=item.trip?positionAtElapsed(item.trip,progress):item.courier;if(!valid(point))return
  item.marker.setLatLng([point.latitude,point.longitude])
  if(item.trip)trimRouteBehindMarker(item,point,progress)
  if(item.trip?.status==='RUNNING'){
   const next=positionAtElapsed(item.trip,progress+2),dx=(next.longitude-point.longitude)*Math.cos(point.latitude*Math.PI/180),dy=next.latitude-point.latitude
   if(Math.abs(dx)+Math.abs(dy)>1e-8){const angle=Math.atan2(dx,dy)*180/Math.PI,old=item.heading??angle;item.heading=old+((angle-old+540)%360)-180;const el=item.marker.getElement()?.querySelector('.car-heading');if(el)el.style.transform=`rotate(${item.heading}deg)`}
  }
 })
 if(following.value&&inProgress.value&&now-lastFollow>700){followWhenNeeded(position(activeTrip.value,now));lastFollow=now}
 frame=requestAnimationFrame(animate)
}
function toggleExpanded() { expanded.value=!expanded.value;nextTick(()=>map?.invalidateSize({pan:false})) }
function keydown(event) { if(event.key==='Escape'&&expanded.value){expanded.value=false;nextTick(()=>map?.invalidateSize({pan:false}))} }
function retryTiles(){tilesFailed.value=false;tiles?.redraw();if(fallbackRoads)map.removeLayer(fallbackRoads)}
watch(()=>[props.orders,props.couriers,props.trips,props.focusOrder,props.road,showTraffic.value],render,{deep:true})
watch(()=>[props.focusTripId,props.focusOrder?.id],()=>nextTick(()=>{render();fit()}))
watch(()=>[props.road,props.focusOrder?.fromLatitude,props.focusOrder?.fromLongitude,props.focusOrder?.toLatitude,props.focusOrder?.toLongitude],()=>nextTick(()=>{render();fit()}))
watch(()=>props.pickMode,()=>map?.closePopup())
watch(tilesFailed,failed=>{if(fallbackRoads&&map){if(failed)fallbackRoads.addTo(map);else map.removeLayer(fallbackRoads)}})
let originalOverflow=''
watch(expanded,value=>{if(value){originalOverflow=document.body.style.overflow;document.body.style.overflow='hidden'}else document.body.style.overflow=originalOverflow;if(map){if(value)map.scrollWheelZoom.enable();else map.scrollWheelZoom.disable()}})
let tileErrors=0,cycleHadError=false
onMounted(async()=>{
 await nextTick();if(stopped)return
 map=L.map(element.value,{zoomControl:false,scrollWheelZoom:false}).setView([55.766,37.608],13)
 L.control.zoom({position:'bottomright'}).addTo(map)
 tiles=L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'}).addTo(map)
 tiles.on('loading',()=>cycleHadError=false)
 tiles.on('tileerror',()=>{cycleHadError=true;if(++tileErrors>=2)tilesFailed.value=true})
 tiles.on('load',()=>{if(!cycleHadError){tilesFailed.value=false;tileErrors=0}})
 routes=L.layerGroup().addTo(map);stops=L.layerGroup().addTo(map)
 map.on('dragstart',()=>following.value=false)
 map.on('click',event=>{if(props.pickMode)emit('pick',{field:props.pickMode,latitude:event.latlng.lat,longitude:event.latlng.lng})})
 observer=new ResizeObserver(()=>map?.invalidateSize({pan:false}));observer.observe(element.value)
 document.addEventListener('keydown',keydown)
 timer=setInterval(()=>clock.value=performance.now(),500)
 render();frame=requestAnimationFrame(animate)
 try{const roads=await api('/deliveries/api/geo/roads');if(!stopped){fallbackRoads=L.geoJSON(roads,{style:{color:'#b8c5d1',weight:3,opacity:.7},interactive:false});if(tilesFailed.value)fallbackRoads.addTo(map)}}catch{}
})
onBeforeUnmount(()=>{if(expanded.value)document.body.style.overflow=originalOverflow;stopped=true;cancelAnimationFrame(frame);clearInterval(timer);observer?.disconnect();document.removeEventListener('keydown',keydown);map?.remove();map=null;cars.clear()})
</script>
<template>
 <div class="map-shell" :class="{compact,expanded,'picking-location':pickMode}" data-testid="map-shell">
  <div ref="element" class="leaflet-map" data-testid="delivery-map" aria-label="Карта доставки"></div>
  <div v-if="pickMode" class="pick-banner" role="status">
    <b>{{pickMode === 'from' ? 'Кликните на карте — точка отправления' : 'Кликните на карте — точка получения'}}</b>
    <span>Можно поменять, кликнув в другое место. Или отмените кнопкой «Отменить выбор» на форме.</span>
  </div>
  <div class="map-topline"><div class="map-title"><i class="live-dot" :class="{'offline-dot':!synced,'idle-dot':!inProgress}"></i><span>{{title}}</span><small v-if="inProgress">{{synced?'Расчётное положение · обновляется':'Связь потеряна · последнее положение'}}</small></div><div class="map-buttons"><button type="button" @click="following=false;fit()" aria-label="Показать весь маршрут" title="Весь маршрут"><svg viewBox="0 0 24 24"><path d="M9 3H3v6M15 3h6v6M3 15v6h6M21 15v6h-6M8 8h8v8H8z"/></svg></button><button v-if="inProgress" type="button" :class="{selected:following}" @click="following=!following" aria-label="Следовать за курьером" title="Следовать за курьером"><svg viewBox="0 0 24 24"><path d="M21 3L14 21l-4-7-7-4zM10 14L21 3"/></svg></button><button type="button" @click="toggleExpanded" :aria-label="expanded?'Свернуть карту':'Развернуть карту'" :title="expanded?'Свернуть':'На весь экран'"><svg viewBox="0 0 24 24"><path v-if="expanded" d="M5 5l14 14M19 5L5 19"/><path v-else d="M3 9V3h6M15 3h6v6M21 15v6h-6M9 21H3v-6"/></svg></button></div></div>
  <div v-if="activeTrip||road" class="map-traffic"><button type="button" :class="{enabled:showTraffic}" @click="showTraffic=!showTraffic" :aria-pressed="showTraffic">{{showTraffic?'●':'○'}} Пробки</button><span>{{trafficText}}</span><a v-if="currentRoad?.trafficStatus==='LIVE'" href="https://www.tomtom.com/" target="_blank" rel="noopener noreferrer">TomTom</a></div>
  <div v-if="tilesFailed" class="map-fallback">Подложка недоступна. Маршрут и сохранённые дороги видны.<button type="button" @click="retryTiles">Повторить</button></div>
  <div class="map-key"><span><i class="legend-pickup"></i>Забор груза</span><span><i class="legend-drop"></i>Получение</span><span><i class="legend-route"></i>Маршрут</span><span v-if="showTraffic&&currentRoad?.trafficStatus==='LIVE'"><i class="legend-traffic"></i>Задержка</span></div>
 </div>
</template>
