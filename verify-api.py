#!/usr/bin/env python3
"""End-to-end checks through Gateway; creates its own temporary test account."""
import base64,json,sys,time,uuid,urllib.request,urllib.error
from pathlib import Path
ROOT=Path(__file__).resolve().parent
BASE='http://localhost:8080'
checks=[]

def check(name,ok,detail=None):
 checks.append({'name':name,'passed':bool(ok)})
 print(('PASS ' if ok else 'FAIL ')+name,flush=True)
 if not ok:raise AssertionError(f'{name}: {detail}')

def request(method,path,body=None,token=None,expected=200):
 headers={'Content-Type':'application/json'}
 if token:headers['Authorization']='Bearer '+token
 req=urllib.request.Request(BASE+path,None if body is None else json.dumps(body).encode(),headers,method=method)
 try:
  with urllib.request.urlopen(req,timeout=35) as r:status=r.status;raw=r.read()
 except urllib.error.HTTPError as e:status=e.code;raw=e.read()
 try:data=json.loads(raw) if raw else None
 except:data=raw.decode(errors='replace')[:150]
 if status!=expected:raise AssertionError(f'{method} {path}: expected {expected}, got {status}: {data}')
 return data

def login(email,password):return request('POST','/users/api/users/login',{'email':email,'password':password})
def wait_for(path,token,predicate,seconds=35):
 until=time.monotonic()+seconds
 while time.monotonic()<until:
  data=request('GET',path,token=token)
  if predicate(data):return data
  time.sleep(.3)
 raise AssertionError('Timed out waiting for '+path)

def main():
 deadline=time.monotonic()+90
 while time.monotonic()<deadline:
  try:
   request('GET','/deliveries/api/geo/demo-addresses');break
  except Exception:time.sleep(.5)
 admin=login('admin@delivery.local','admin123');a=admin['token']
 courier=login('courier@delivery.local','courier123');c=courier['token']
 check('Admin and courier login issue signed sessions',bool(a and c))
 request('GET','/deliveries/api/deliveries',expected=401)
 check('Anonymous access to orders is rejected',True)
 email='verify-'+uuid.uuid4().hex[:10]+'@example.test'
 created=request('POST','/users/api/users/register',{'email':email,'name':'Проверка доставки','password':'verify123'},expected=201)
 user=login(email,'verify123');u=user['token'];uid=user['id']
 check('Registration and login work',created['id']==uid)
 request('GET','/users/api/users',token=u,expected=403)
 request('GET','/deliveries/api/deliveries/user/1',token=u,expected=403)
 request('POST','/deliveries/api/trips',{'orderIds':[1],'courierId':1,'speed':60},u,403)
 check('User cannot read other accounts or assign couriers',True)
 me=request('GET','/users/api/users/me',token=u)
 check('Password and hash are never returned','passwordHash' not in me and 'password' not in me)
 addresses=request('GET','/deliveries/api/geo/demo-addresses')
 def cargo(index=0,**changes):
  origin=addresses[index];destination=addresses[index+2]
  data={'userId':uid,'fromCountry':'russia','toCountry':'russia','fromAddress':origin['display_name'],'toAddress':destination['display_name'],'fromLatitude':origin['latitude'],'fromLongitude':origin['longitude'],'toLatitude':destination['latitude'],'toLongitude':destination['longitude'],'cargoType':'Проверочный груз','weightKg':25,'lengthCm':45,'widthCm':35,'heightCm':30,'urgent':False,'careful':False,'promoCode':''};data.update(changes);return data
 quote=request('POST','/deliveries/api/deliveries/quote',cargo(),u)
 check('Quote contains actual road geometry and duration',len(quote['road']['points'])>5 and quote['durationSeconds']>0)
 request('POST','/deliveries/api/deliveries',cargo(weightKg=-1),u,400)
 request('POST','/deliveries/api/deliveries',cargo(fromLatitude=None),u,400)
 request('POST','/deliveries/api/deliveries',cargo(toCountry='USA'),u,400)
 request('POST','/deliveries/api/deliveries',cargo(promoCode='UNKNOWN'),u,400)
 request('POST','/deliveries/api/deliveries',cargo(userId=1),u,403)
 check('Invalid cargo, missing coordinates, unsupported country and forged owner are rejected',True)
 first=request('POST','/deliveries/api/deliveries',cargo(),u,201)
 second=request('POST','/deliveries/api/deliveries',cargo(1),u,201)
 heavy=request('POST','/deliveries/api/deliveries',cargo(weightKg=1200,lengthCm=250),u,201)
 request('POST','/deliveries/api/deliveries',cargo(),u,400)
 check('Active order limit works',True)
 check('Checkout price equals saved price',first['price']==quote['price'])
 check('Dimensions choose a larger vehicle',heavy['transport']=='TRUCK')
 fleet=request('GET','/couriers/api/couriers',token=a)
 # Prefer the demonstration courier, but never try to reuse a driver who is already on a trip.
 # A clean checkout and a long-running demo therefore use the same verification script safely.
 eligible=[d for d in fleet if d.get('available') and not d.get('activeTripId') and d.get('capacityKg',0)>=60]
 driver=next((d for d in eligible if d.get('userId')==courier['id']),next(iter(eligible),None))
 if not driver: raise AssertionError('No available courier for an isolated verification trip')
 driver_token=c if driver.get('userId')==courier['id'] else a
 plan={'orderIds':[first['id'],second['id']],'courierId':driver['id'],'speed':1}
 before=request('POST','/deliveries/api/trips/preview',plan,a)
 check('Pooling saves real road distance',before['savedMeters']>0 and before['sharedMeters']<before['separateMeters'] and before['discountPercent']>0)
 check('Pooling distance calculation reconciles exactly',abs((before['separateMeters']-before['sharedMeters'])-before['savedMeters'])<1 and 0<before['discountPercent']<=15)
 current=request('GET',f"/deliveries/api/deliveries/{first['id']}",token=u)
 check('Preview does not assign orders',current['status']=='CREATED' and current['tripId'] is None)
 request('POST','/deliveries/api/trips/preview',dict(plan,orderIds=[first['id'],heavy['id']]),a,400)
 request('POST','/deliveries/api/trips/preview',dict(plan,orderIds=[first['id'],first['id']]),a,400)
 check('Combined capacity and duplicate orders are checked',True)
 trip=request('POST','/deliveries/api/trips',plan,a)
 tid=trip['id'];path=f'/deliveries/api/trips/{tid}'
 assigned=request('GET',f"/deliveries/api/deliveries/{first['id']}",token=u)
 check('Pooled discount is saved on the order',assigned['poolDiscount']>0 and assigned['price']<assigned['basePrice'])
 request('POST',f"/deliveries/api/deliveries/{first['id']}/confirm",{'code':'000000'},a,400)
 check('Cannot complete delivery before arrival',True)
 request('POST',path+'/start',token=driver_token)
 time.sleep(1)
 moving=request('GET',path,token=u)
 check('Customer sees the same assigned trip',moving['courierId']==driver['id'] and moving['status']=='RUNNING')
 check('Trip ETA is based on the moving leg',moving['estimatedArrival']>moving['serverTime'] and moving['remainingSeconds']>0)
 check('Vehicle moves from its initial road position',moving['position']!=trip['position'])
 time.sleep(.8); moving_later=request('GET',path,token=u)
 check('Vehicle never rewinds between fresh trip snapshots',moving_later['stopIndex']>moving['stopIndex'] or (moving_later['stopIndex']==moving['stopIndex'] and moving_later['elapsedSeconds']>=moving['elapsedSeconds']))
 paused=request('POST',path+'/incident',{'type':'BREAKDOWN'},a)
 time.sleep(.7);still=request('GET',path,token=u)
 check('Breakdown freezes vehicle and ETA',still['status']=='PAUSED' and still['position']==paused['position'] and still['estimatedArrival']==0)
 fleet=request('GET','/couriers/api/couriers',token=a)
 spare=next(d for d in fleet if d['available'] and d['capacityKg']>=60)
 help_trip=request('POST',path+'/rescue',{'courierId':spare['id']},a)
 check('Replacement drives to the physical handover point',help_trip['stops'][0]['kind']=='TRANSFER' and help_trip['position']!=paused['position'])
 old_order=request('GET',f"/deliveries/api/deliveries/{first['id']}",token=u)
 check('Cargo stays with original courier until handover',old_order['courierId']==driver['id'])
 hpath=f"/deliveries/api/trips/{help_trip['id']}"
 request('PATCH',hpath+'/speed?value=300',token=a)
 wait_for(path,a,lambda t:t['status']=='TRANSFERRED',seconds=35)
 handed=request('GET',f"/deliveries/api/deliveries/{first['id']}",token=u)
 check('Cargo switches courier only after physical arrival',handed['courierId']==spare['id'] and handed['tripId']==help_trip['id'])
 for _ in range(2):
  arrived=wait_for(hpath,a,lambda t:t['status']=='WAITING_CODE',seconds=40)
  oid=arrived['stops'][arrived['stopIndex']]['orderId']
  parcel=request('GET',f'/deliveries/api/deliveries/{oid}/passport',token=u)
  public=request('GET','/deliveries/api/passports/'+parcel['order']['passportToken'])
  check(f'Public passport hides recipient code for order {oid}','confirmationCode' not in public and 'confirmationCode' not in public['order'])
  request('PATCH',f'/deliveries/api/deliveries/{oid}/cancel',token=u,expected=400)
  wrong='999999' if parcel['confirmationCode']!='999999' else '111111'
  request('POST',f'/deliveries/api/deliveries/{oid}/confirm',{'code':wrong},a,400)
  request('POST',f'/deliveries/api/deliveries/{oid}/confirm',{'code':parcel['confirmationCode']},u,403)
  done=request('POST',f'/deliveries/api/deliveries/{oid}/confirm',{'code':parcel['confirmationCode']},a)
  check(f'Correct code completes order {oid}',done['status']=='DELIVERED')
 finished=wait_for(hpath,a,lambda t:t['status']=='COMPLETED')
 fleet=wait_for('/couriers/api/couriers',a,lambda f:next(d for d in f if d['id']==spare['id'])['available'])
 check('Completed trip releases the courier',True)
 # A small valid PNG checks storage, retrieval and validation of parcel photos.
 png='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII='
 photo=request('POST',f"/deliveries/api/deliveries/{first['id']}/photos",{'data':png,'stage':'Упаковка'},u,201)
 request('POST',f"/deliveries/api/deliveries/{first['id']}/photos",{'data':'data:image/png;base64,AAAA','stage':'Упаковка'},u,400)
 saved=request('GET',f"/deliveries/api/deliveries/{first['id']}/passport",token=u)
 check('Photo is saved and returned in passport',any(p['id']==photo['id'] for p in saved['photos']))
 check('History includes handover and confirmation',any('передан резервному' in h['comment'] for h in saved['history']) and any('одноразовым кодом' in h['comment'] for h in saved['history']))
 request('PATCH',f"/deliveries/api/deliveries/{heavy['id']}/cancel",token=u)
 check('Unassigned order can be cancelled',True)
 request('PATCH',f"/couriers/api/couriers/{driver['id']}/availability?value=true",token=a)
 road_order=request('POST','/deliveries/api/deliveries',cargo(),u,201)
 road_trip=request('POST','/deliveries/api/trips',{'orderIds':[road_order['id']],'courierId':driver['id'],'speed':1},a)
 rpath=f"/deliveries/api/trips/{road_trip['id']}"
 request('POST',rpath+'/start',token=a)
 closure=request('POST',rpath+'/incident',{'type':'ROAD_CLOSURE'},a)
 check('Road closure creates an auditable incident',closure['incident']['type']=='ROAD_CLOSURE' and closure['status'] in ['RUNNING','PAUSED'])
 resolved=request('POST',rpath+'/resolve',token=a)
 check('Resolving incident resumes the trip',resolved['status']=='RUNNING' and resolved['incident'] is None)
 cancelled=request('PATCH',f"/deliveries/api/deliveries/{road_order['id']}/cancel",token=u)
 check('Cancellation before pickup safely dissolves trip',cancelled['status']=='CANCELLED')
 text='Проверка сохранения сообщения '+uuid.uuid4().hex[:6]
 message=request('POST','/users/api/support',{'userId':uid,'text':text},u,200)
 request('POST','/users/api/support',{'userId':uid,'text':'Ответ диспетчера'},a)
 thread=request('GET',f'/users/api/support/{uid}',token=u)
 check('Support messages reach both client and dispatcher',len(thread)==2 and any(m['text']==text for m in thread))
 # Courier application uses a separate normal user, then admin approves it.
 app_email='driver-'+uuid.uuid4().hex[:8]+'@example.test';request('POST','/users/api/users/register',{'email':app_email,'name':'Новый курьер','password':'driver123'},expected=201)
 app_user=login(app_email,'driver123');au=app_user['token']
 application=request('POST','/couriers/api/applications',{'fullName':'Новый Курьер','phone':'+79'+str(int(time.time()))[-9:],'birthDate':'1995-01-01','city':'Москва','transport':'CAR','vehicleModel':'Lada Largus','plate':'А 123 ВС 77','safetyConfirmed':True},au,201)
 reviewed=request('POST',f"/couriers/api/applications/{application['id']}/review",{'approved':True,'comment':'Проверено'},a)
 fresh=login(app_email,'driver123')
 check('Approved application creates a linked courier account',reviewed['status']=='APPROVED' and fresh['role']=='COURIER')
 profile=request('GET','/couriers/api/couriers/me',token=fresh['token'])
 check('Courier profile uses actual account identity',profile['userId']==app_user['id'])
 state={'email':email,'password':'verify123','userId':uid,'orderId':first['id'],'photoId':photo['id'],'tripId':help_trip['id'],'messageId':message['id'],'passportToken':first['passportToken']}
 (ROOT/'logs').mkdir(exist_ok=True);(ROOT/'logs'/'verification-state.json').write_text(json.dumps(state))
 check('Verification state saved for restart check',True)

def persistence():
 state=json.loads((ROOT/'logs'/'verification-state.json').read_text());user=login(state['email'],state['password']);u=user['token']
 parcel=request('GET',f"/deliveries/api/deliveries/{state['orderId']}/passport",token=u)
 check('Order remains delivered after restart',parcel['order']['status']=='DELIVERED')
 check('Passport identity and photos survive restart',parcel['order']['passportToken']==state['passportToken'] and any(p['id']==state['photoId'] for p in parcel['photos']))
 thread=request('GET',f"/users/api/support/{state['userId']}",token=u)
 check('Support thread survives restart',any(m['id']==state['messageId'] for m in thread))
 trip=request('GET',f"/deliveries/api/trips/{state['tripId']}",token=u)
 check('Trip remains completed after restart',trip['status']=='COMPLETED')

if __name__=='__main__':
 try:
  persistence() if '--persistence' in sys.argv else main()
 except Exception as e:
  print('FAILED:',str(e),flush=True);checks.append({'name':str(e),'passed':False})
 finally:
  (ROOT/'logs').mkdir(exist_ok=True)
  output=ROOT/'logs'/('persistence.json' if '--persistence' in sys.argv else 'verification.json');output.write_text(json.dumps(checks,ensure_ascii=False,indent=2))
  print(f'{sum(x["passed"] for x in checks)}/{len(checks)} checks passed',flush=True)
  sys.exit(0 if checks and all(x['passed'] for x in checks) else 1)
