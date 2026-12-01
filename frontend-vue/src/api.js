import { ref } from 'vue'
function restore() { try { const value=JSON.parse(localStorage.getItem('delivery-session')||'null');return value?.token&&value?.id?value:null } catch { return null } }
export const session=ref(restore())
export function saveSession(value) { session.value=value;if(value)localStorage.setItem('delivery-session',JSON.stringify(value));else localStorage.removeItem('delivery-session') }
export async function api(path, options={}) {
  const requestToken=session.value?.token
  const controller=new AbortController(),timeout=setTimeout(()=>controller.abort(),30000)
  try {
    const response=await fetch(path,{...options,signal:options.signal||controller.signal,headers:{'Content-Type':'application/json',...(requestToken?{Authorization:`Bearer ${requestToken}`} : {}),...(options.headers||{})}})
    const data=await response.json().catch(()=>({}))
    if(!response.ok){if(response.status===401&&session.value?.token===requestToken&&requestToken){saveSession(null);window.dispatchEvent(new Event('session-expired'))}throw new Error(data.error||`Не удалось выполнить запрос (${response.status})`)}
    const stamp=value=>{if(value?.serverTime)value._receivedAt=performance.now();return value}
    return Array.isArray(data)?data.map(stamp):stamp(data)
  } catch(error) {if(error.name==='AbortError')throw new Error('Сервис не ответил вовремя. Повторите запрос.');if(error instanceof TypeError)throw new Error('Нет соединения с сервером. Последние полученные данные сохранены на экране.');throw error}
  finally {clearTimeout(timeout)}
}
export function post(path, body) { return api(path,{method:'POST',body:body===undefined?undefined:JSON.stringify(body)}) }
export const labels={CREATED:'Новый',ACCEPTED:'Назначен',IN_TRANSIT:'В пути',DELIVERED:'Доставлен',CANCELLED:'Отменён',PLANNED:'Готов к выезду',RUNNING:'В движении',PAUSED:'Приостановлен',WAITING_CODE:'У получателя',COMPLETED:'Завершён',TRANSFERRED:'Грузы переданы'}
export const transportLabels={WALKING_COURIER:'Пеший курьер',BICYCLE:'Велосипед',CAR:'Автомобиль',TRUCK:'Грузовик'}
export const money=value=>Number(value||0).toLocaleString('ru-RU',{minimumFractionDigits:0,maximumFractionDigits:2})+' ₽'
export const km=value=>(Number(value||0)/1000).toLocaleString('ru-RU',{maximumFractionDigits:1})+' км'
export function duration(value) {const sec=Math.max(0,Math.ceil(value||0));if(sec<60)return sec+' с';const min=Math.ceil(sec/60);if(min<60)return min+' мин';return Math.floor(min/60)+' ч '+(min%60)+' мин'}
export const dateTime=value=>value?new Date(value).toLocaleString('ru-RU',{day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'}):'—'
export function receivedAge(trip, now=performance.now()) { return Number.isFinite(trip?._receivedAt)?Math.max(0,(now-trip._receivedAt)/1000):0 }
export function elapsed(trip, now=performance.now()) {const road=trip?.legs?.[trip.stopIndex];if(!road)return 0;const delta=trip.status==='RUNNING'?Math.min(4,receivedAge(trip,now))*trip.speed:0;return Math.min(road.durationSeconds,Math.max(0,trip.elapsedSeconds+delta))}
export function remaining(trip, now=performance.now()) {const road=trip?.legs?.[trip.stopIndex];return road?Math.max(0,(road.durationSeconds-elapsed(trip,now))/trip.speed):0}
export function positionAtElapsed(trip, elapsedSeconds=0) {
  const road=trip?.legs?.[trip.stopIndex];if(!road?.points?.length)return trip?.position
  if(road.durationSeconds<=0||!road.meters?.length)return road.points[road.points.length-1]
  const target=Math.min(road.durationSeconds,Math.max(0,elapsedSeconds))/road.durationSeconds*road.distanceMeters
  let low=0,high=road.meters.length-1;while(low<high){const middle=Math.floor((low+high)/2);if(road.meters[middle]<target)low=middle+1;else high=middle}
  if(low===0)return road.points[0];const a=road.points[low-1],b=road.points[low],length=road.meters[low]-road.meters[low-1],t=length?(target-road.meters[low-1])/length:0
  return {latitude:a.latitude+(b.latitude-a.latitude)*t,longitude:a.longitude+(b.longitude-a.longitude)*t}
}
export function position(trip, now=performance.now(),ahead=0) { return positionAtElapsed(trip,elapsed(trip,now)+ahead) }
export function polling(task, delay=2000) {let stopped=false,timer;async function run(){if(stopped)return;try{await task()}finally{if(!stopped)timer=setTimeout(run,delay)}}run();return()=>{stopped=true;clearTimeout(timer)}}

export function trafficLabel(road) {
  const status=road?.trafficStatus
  if(status==='LIVE')return road.trafficDelaySeconds>15?'По данным дорог · задержка +'+duration(road.trafficDelaySeconds):'Данные дорог обновлены · без заметных задержек'
  if(status==='STALE')return 'Данные пробок устарели · последняя оценка'
  if(status==='NOT_APPLICABLE')return 'Для этого участка пробки не учитываются'
  if(status==='PENDING')return 'Получаем дорожную обстановку…'
  if(status==='ROAD_CLOSURE')return 'Есть перекрытие · требуется проверка маршрута'
  if(status==='ROUTE_CHANGED')return 'Дорога изменилась · время пока расчётное'
  if(status==='UNAVAILABLE')return 'Источник пробок недоступен · время рассчитано по маршруту'
  if(status==='NOT_CONFIGURED')return 'Пробки не подключены · время рассчитано по дорожному маршруту'
  return 'Нет данных о пробках · время рассчитано по дорожному маршруту'
}
