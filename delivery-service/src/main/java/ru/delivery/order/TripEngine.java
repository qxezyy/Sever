package ru.delivery.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.delivery.shared.Auth;

@Service
public class TripEngine {
    private final TripRepository trips;private final OrderRepository orders;private final HistoryRepository history;
    private final RoutingService routing;private final FleetApi fleet;private final ObjectMapper mapper;private final TransactionTemplate tx;
    private volatile boolean ready;
    private TrafficService traffic;
    @org.springframework.beans.factory.annotation.Autowired
    public void setTrafficService(TrafficService service){this.traffic=service;}

    private record TrafficWork(Long id,int index,Road road,double elapsed,String transport){}
    @Scheduled(fixedDelay=60000,initialDelay=5000)
    public void refreshTraffic(){
        if(!ready||traffic==null||!traffic.configured())return;
        List<TrafficWork> pending;
        synchronized(this){pending=tx.execute(s->{List<TrafficWork> work=new ArrayList<>();
            for(Trip row:trips.findAll()){TripState t=decode(row);if(!List.of("PLANNED","RUNNING").contains(t.status)||!List.of("CAR","TRUCK").contains(t.transport))continue;
                for(int i=t.stopIndex;i<t.legs.size();i++){Road road=t.legs.get(i);if(System.currentTimeMillis()-road.trafficCheckedAt<55000)continue;
                    work.add(new TrafficWork(t.id,i,road,i==t.stopIndex?t.elapsedSeconds:0,t.transport));}}
            return work;});}
        // HTTP calls run outside the movement lock and database transactions.
        for(TrafficWork work:pending){TrafficService.Assessment assessment=traffic.assess(work.road,work.elapsed,work.transport);
            synchronized(this){tx.executeWithoutResult(s->{TripState t=get(work.id);if(!List.of("PLANNED","RUNNING").contains(t.status)||t.stopIndex>work.index||work.index>=t.legs.size())return;
                advance(t);if(t.stopIndex>work.index){save(t);return;}Road road=t.legs.get(work.index);
                if(!road.points.equals(work.road.points))return;
                road.trafficCheckedAt=System.currentTimeMillis();
                if(assessment.status().equals("LIVE")){
                    double fraction=Math.min(.999999,Math.max(0,work.elapsed/work.road.durationSeconds));
                    double duration=assessment.seconds()/(1-fraction);
                    if(work.index==t.stopIndex)t.elapsedSeconds=road.retime(duration,t.elapsedSeconds);else road.durationSeconds=Math.max(1,duration);
                    road.trafficStatus="LIVE";road.trafficUpdatedAt=assessment.updatedAt();road.trafficDelaySeconds=assessment.delaySeconds();road.trafficSections=new ArrayList<>(assessment.sections());
                }else{road.trafficStatus=assessment.status();road.trafficSections=new ArrayList<>(assessment.sections());if(assessment.updatedAt()>0)road.trafficUpdatedAt=assessment.updatedAt();}
                save(t);
            });}
        }
    }
    public TripEngine(TripRepository trips,OrderRepository orders,HistoryRepository history,RoutingService routing,FleetApi fleet,ObjectMapper mapper,org.springframework.transaction.PlatformTransactionManager manager){
        this.trips=trips;this.orders=orders;this.history=history;this.routing=routing;this.fleet=fleet;this.mapper=mapper;this.tx=new TransactionTemplate(manager);
    }
    private TripState decode(Trip row){try{return mapper.readValue(row.stateJson,TripState.class);}catch(Exception e){throw new IllegalStateException("Повреждены данные рейса "+row.id,e);}}
    private TripState get(Long id){return decode(trips.findById(id).orElseThrow(()->new NoSuchElementException("Рейс не найден")));}
    private void save(TripState state){try{if(state.incident!=null){for(int i=0;i<state.incidents.size();i++)if(state.incidents.get(i).createdAt==state.incident.createdAt)state.incidents.set(i,state.incident);}Trip row=trips.findById(state.id).orElseThrow();row.courierId=state.courierId;row.status=state.status;row.stateJson=mapper.writeValueAsString(state);trips.save(row);}catch(Exception e){throw new IllegalStateException(e);}}
    private void insert(TripState state){Trip row=new Trip();row.courierId=state.courierId;row.status=state.status;row.stateJson="{}";trips.saveAndFlush(row);state.id=row.id;save(state);}
    public void event(DeliveryOrder order,String comment){StatusHistory item=new StatusHistory();item.orderId=order.id;item.status=order.status.name();item.comment=comment;history.save(item);}
    private DeliveryOrder order(Long id){return orders.findById(id).orElseThrow(()->new NoSuchElementException("Заказ не найден"));}
    private boolean active(String status){return List.of("PLANNED","RUNNING","PAUSED","WAITING_CODE").contains(status);}
    private void authorized(TripState state,Auth.Identity user){if(!user.admin()&&!Objects.equals(state.courierUserId,user.id()))Auth.forbidden();}
    @EventListener(ApplicationReadyEvent.class)
    public synchronized void resume(){tx.executeWithoutResult(s->{for(Trip row:trips.findAll()){TripState t=decode(row);if(active(t.status)){t.lastTick=System.currentTimeMillis();save(t);}}});ready=true;}
    @Scheduled(fixedDelay=500)
    public synchronized void tick(){if(!ready)return;try{tx.executeWithoutResult(s->{for(Trip row:trips.findAll()){TripState t=decode(row);if(active(t.status)||t.needsRelease){advance(t);sync(t);save(t);}}});}catch(Exception ex){LoggerFactory.getLogger(getClass()).error("Trip update failed",ex);}}
    private void advance(TripState state){
        long now=System.currentTimeMillis();double budget=Math.max(0,(now-state.lastTick)/1000.0)*state.speed;state.lastTick=now;
        if(!state.status.equals("RUNNING"))return;
        while(state.stopIndex<state.stops.size()){
            Road road=state.legs.get(state.stopIndex);
            if(road.trafficStatus.equals("ROAD_CLOSURE")&&state.incident==null){
                state.position=road.at(state.elapsedSeconds);state.status="PAUSED";
                Road.Point point=road.trafficSections.isEmpty()?state.position:road.trafficSections.get(0).points().get(0);
                state.incident=new TripState.Incident("ROAD_CLOSURE","По данным TomTom дорога перекрыта. Рейс приостановлен; требуется объезд.",point);
                state.incident.source="TOMTOM";state.incidents.add(state.incident);
                for(Long oid:state.orderIds)event(order(oid),state.incident.description);
                return;
            }
            double left=Math.max(0,road.durationSeconds-state.elapsedSeconds);
            if(budget<left){state.elapsedSeconds+=budget;state.position=road.at(state.elapsedSeconds);return;}
            budget-=left;state.elapsedSeconds=road.durationSeconds;state.position=road.at(road.durationSeconds);
            TripState.Stop stop=state.stops.get(state.stopIndex);
            if(stop.kind.equals("DROP")){state.status="WAITING_CODE";event(order(stop.orderId),"Курьер прибыл к получателю. Ожидается одноразовый код.");return;}
            if(stop.kind.equals("PICKUP")){
                DeliveryOrder order=order(stop.orderId);if(order.status==DeliveryOrder.Status.ACCEPTED){order.status=DeliveryOrder.Status.IN_TRANSIT;orders.save(order);event(order,"Груз принят курьером. Начата перевозка.");}
            }
            if(stop.kind.equals("TRANSFER"))handover(state);
            stop.done=true;state.stopIndex++;state.elapsedSeconds=0;
        }
        complete(state);
    }
    private void clearIncident(TripState state){if(state.incident!=null){state.incident.resolvedAt=System.currentTimeMillis();for(int i=0;i<state.incidents.size();i++)if(state.incidents.get(i).createdAt==state.incident.createdAt)state.incidents.set(i,state.incident);state.incident=null;}}
    private void complete(TripState state){clearIncident(state);state.status="COMPLETED";state.needsRelease=true;state.elapsedSeconds=0;}
    private void sync(TripState state){
        long now=System.currentTimeMillis();if(now-state.lastPositionSync<3000&&!state.needsRelease)return;
        try{if(state.position!=null)fleet.position(state.courierId,state.position);if(state.needsRelease){fleet.release(state.courierId,state.id);state.needsRelease=false;}state.lastPositionSync=now;}
        catch(Exception ignored){ /* Delivery state remains authoritative; synchronize fleet after recovery. */ }
    }
    private TripState snapshot(TripState state){
        state.shipmentCount=state.orderIds.size();TripTiming.fill(state,System.currentTimeMillis());
        for(Road road:state.legs){if(road.trafficStatus.equals("LIVE")&&System.currentTimeMillis()-road.trafficUpdatedAt>120000)road.trafficStatus="STALE";else if(road.trafficStatus.equals("NOT_CONFIGURED")&&traffic!=null&&traffic.configured())road.trafficStatus="PENDING";}
        return state;
    }
    public synchronized List<TripState> list(Auth.Identity user){return tx.execute(s->{List<TripState> result=new ArrayList<>();for(Trip row:trips.findAll()){
        TripState t=decode(row);boolean own=t.orderIds.stream().anyMatch(id->Objects.equals(order(id).userId,user.id()));
        if(user.admin()||Objects.equals(t.courierUserId,user.id())||own)result.add(redact(snapshot(t),user));
    }result.sort(Comparator.comparing((TripState t)->t.id).reversed());return result;});}
    public synchronized TripState view(Long id,Auth.Identity user){return tx.execute(s->{TripState t=get(id);boolean own=t.orderIds.stream().anyMatch(oid->Objects.equals(order(oid).userId,user.id()));if(!user.admin()&&!Objects.equals(t.courierUserId,user.id())&&!own)Auth.forbidden();return redact(snapshot(t),user);});}
    private TripState redact(TripState t,Auth.Identity user){if(!user.admin()&&!user.courier()){for(TripState.Stop stop:t.stops){if(stop.orderId!=null&&!Objects.equals(order(stop.orderId).userId,user.id())){stop.orderId=null;stop.title="Промежуточная остановка совместного рейса";}}t.orderIds=t.orderIds.stream().filter(id->Objects.equals(order(id).userId,user.id())).toList();t.arrivals=t.arrivals.stream().filter(a->t.orderIds.contains(a.orderId())).toList();}return t;}
    public synchronized boolean carried(Long orderId,Auth.Identity user){return Boolean.TRUE.equals(tx.execute(s->trips.findAll().stream().map(this::decode).anyMatch(t->Objects.equals(t.courierUserId,user.id())&&t.orderIds.contains(orderId))));}
    private void compatible(List<DeliveryOrder> items,FleetApi.Driver driver){
        double kg=0,volume=0;for(DeliveryOrder o:items){kg+=o.weightKg;volume+=o.volume();if(Math.max(o.lengthCm,Math.max(o.widthCm,o.heightCm))>driver.maxDimensionCm)throw new IllegalArgumentException("Габариты заказа №"+o.id+" не подходят машине");}
        if(kg>driver.capacityKg||volume>driver.volumeM3)throw new IllegalArgumentException("Грузы превышают общую вместимость выбранного транспорта");
        if(items.size()>1){DeliveryOrder first=items.get(0);for(DeliveryOrder o:items){
            if(!first.fromCountry.equalsIgnoreCase(o.fromCountry)||!first.toCountry.equalsIgnoreCase(o.toCountry)||Road.distance(first.pickup(),o.pickup())>5000||Road.distance(first.dropoff(),o.dropoff())>10000)throw new IllegalArgumentException("Выберите попутные грузы: заборы до 5 км друг от друга и назначения до 10 км");
            double ax=first.toLongitude-first.fromLongitude,ay=first.toLatitude-first.fromLatitude,bx=o.toLongitude-o.fromLongitude,by=o.toLatitude-o.fromLatitude;
            if(ax*bx+ay*by<0)throw new IllegalArgumentException("Грузы направляются в противоположные стороны");
        }}
    }
    private List<DeliveryOrder> selected(List<Long> ids){
        if(ids==null||ids.isEmpty()||ids.size()>6||new HashSet<>(ids).size()!=ids.size())throw new IllegalArgumentException("Выберите от 1 до 6 различных заказов");
        List<DeliveryOrder> result=new ArrayList<>();for(Long id:ids){DeliveryOrder o=order(id);if(o.status!=DeliveryOrder.Status.CREATED||o.tripId!=null)throw new IllegalArgumentException("Заказ №"+id+" уже назначен или закрыт");result.add(o);}return result;
    }
    private void buildRoads(TripState state,Road.Point start){state.legs=new ArrayList<>();Road.Point from=start;state.sharedMeters=0;for(TripState.Stop stop:state.stops){Road road=routing.route(from,stop.point).forTransport(state.transport);state.legs.add(road);state.sharedMeters+=road.distanceMeters;from=stop.point;}state.position=state.legs.get(0).at(0);}
    private TripState plan(List<Long> ids,Long courierId,double speed,Auth.Identity user){
        if(!List.of(1.0,10.0,60.0,300.0).contains(speed))throw new IllegalArgumentException("Допустимая скорость демонстрации: 1, 10, 60, 300");
        FleetApi.Driver driver=fleet.get(courierId);if(!driver.available||driver.disabled||driver.activeTripId!=null)throw new IllegalArgumentException("Курьер занят или не на линии");
        if(!user.admin()&&!Objects.equals(driver.userId,user.id()))Auth.forbidden();
        List<DeliveryOrder> items=selected(ids);compatible(items,driver);
        TripState t=new TripState();t.courierId=driver.id;t.courierUserId=driver.userId;t.courierName=(driver.name+" "+Objects.toString(driver.lastName,"")).trim();t.vehicleModel=driver.vehicleModel;t.vehiclePlate=driver.vehiclePlate;t.speed=speed;t.transport=driver.transport;t.orderIds=new ArrayList<>(ids);
        List<DeliveryOrder> waiting=new ArrayList<>(items);Road.Point from=driver.point();
        while(!waiting.isEmpty()){final Road.Point here=from;DeliveryOrder nearest=waiting.stream().min(Comparator.comparingDouble(o->Road.distance(here,o.pickup()))).orElseThrow();t.stops.add(new TripState.Stop("PICKUP",nearest.id,nearest.fromAddress,nearest.pickup()));from=nearest.pickup();waiting.remove(nearest);}
        waiting=new ArrayList<>(items);while(!waiting.isEmpty()){final Road.Point here=from;DeliveryOrder nearest=waiting.stream().min(Comparator.comparingDouble(o->Road.distance(here,o.dropoff()))).orElseThrow();t.stops.add(new TripState.Stop("DROP",nearest.id,nearest.toAddress,nearest.dropoff()));from=nearest.dropoff();waiting.remove(nearest);}
        buildRoads(t,driver.point());
        for(DeliveryOrder o:items)t.separateMeters+=routing.route(driver.point(),o.pickup()).distanceMeters+routing.route(o.pickup(),o.dropoff()).distanceMeters;
        t.savedMeters=Math.max(0,t.separateMeters-t.sharedMeters);
        if(items.size()>1&&t.savedMeters<50)throw new IllegalArgumentException("Совместный рейс не сокращает маршрут. Выберите другую пару грузов или другого курьера.");
        t.discountPercent=items.size()>1?Math.min(15,Math.max(1,(int)Math.round(t.savedMeters/t.separateMeters*25))):0;
        return t;
    }
    public synchronized TripState preview(List<Long> ids,Long courierId,double speed,Auth.Identity user){return tx.execute(s->snapshot(plan(ids,courierId,speed,user)));}
    public synchronized TripState create(List<Long> ids,Long courierId,double speed,Auth.Identity user){
        final Long[] reserved=new Long[1];
        try{return tx.execute(s->{TripState t=plan(ids,courierId,speed,user);insert(t);reserved[0]=t.id;fleet.reserve(courierId,t.id);
            for(Long id:ids){DeliveryOrder o=order(id);o.tripId=t.id;o.courierId=courierId;o.status=DeliveryOrder.Status.ACCEPTED;o.poolDiscount=t.discountPercent;o.price=o.basePrice.multiply(BigDecimal.valueOf(1-t.discountPercent/100.0)).setScale(2,RoundingMode.HALF_UP);orders.save(o);event(o,ids.size()>1?"Груз включён в совместный рейс №"+t.id+". Скидка "+t.discountPercent+"%.":"Курьер назначен. Рейс №"+t.id);}
            save(t);return snapshot(t);
        });}catch(RuntimeException ex){if(reserved[0]!=null)try{fleet.release(courierId,reserved[0]);}catch(Exception ignored){}throw ex;}
    }
    public synchronized TripState start(Long id,Auth.Identity user){return tx.execute(s->{TripState t=get(id);authorized(t,user);if(!t.status.equals("PLANNED"))throw new IllegalStateException("Начать можно только подготовленный рейс");t.status="RUNNING";t.lastTick=System.currentTimeMillis();save(t);for(Long oid:t.orderIds)event(order(oid),"Курьер выехал к отправителю");return snapshot(t);});}
    public synchronized TripState speed(Long id,double speed,Auth.Identity user){return tx.execute(s->{TripState t=get(id);authorized(t,user);if(!List.of(1.0,10.0,60.0,300.0).contains(speed))throw new IllegalArgumentException("Некорректная скорость");advance(t);t.speed=speed;save(t);return snapshot(t);});}
    public synchronized TripState incident(Long id,String type,Auth.Identity user){return tx.execute(s->{
        if(!user.admin())Auth.forbidden();TripState t=get(id);advance(t);if(!t.status.equals("RUNNING"))throw new IllegalStateException("Происшествие моделируется только во время движения");if(t.incident!=null)throw new IllegalStateException("Сначала завершите текущее происшествие");
        if(!List.of("BREAKDOWN","ROAD_CLOSURE","COURIER_UNAVAILABLE").contains(type))throw new IllegalArgumentException("Неизвестное происшествие");
        String text=type.equals("BREAKDOWN")?"Поломка машины: рейс приостановлен":type.equals("ROAD_CLOSURE")?"Дорога перекрыта":"Курьер недоступен: движение приостановлено";
        Road current=t.legs.get(t.stopIndex);Road.Point blocked=type.equals("ROAD_CLOSURE")?current.at(t.elapsedSeconds+(current.durationSeconds-t.elapsedSeconds)*.55):t.position;
        TripState.Incident incident=new TripState.Incident(type,text,blocked);t.incident=incident;t.incidents.add(incident);t.status="PAUSED";
        if(type.equals("BREAKDOWN")||type.equals("COURIER_UNAVAILABLE"))fleet.disabled(t.courierId,true);
        if(type.equals("ROAD_CLOSURE")){try{Road detour=routing.route(t.position,t.stops.get(t.stopIndex).point,blocked).forTransport(t.transport);t.legs.set(t.stopIndex,detour);t.elapsedSeconds=0;t.status="RUNNING";incident.description="Перекрытие: построен объезд по дорожной сети";}catch(IllegalStateException ex){incident.description=ex.getMessage();}}
        t.lastTick=System.currentTimeMillis();save(t);for(Long oid:t.orderIds)event(order(oid),incident.description+" (учебный сценарий)");return snapshot(t);
    });}
    public synchronized TripState resolve(Long id,Auth.Identity user){return tx.execute(s->{
        if(!user.admin())Auth.forbidden();TripState t=get(id);if(t.incident==null)throw new IllegalStateException("Нет активного происшествия");if(t.rescueTripId!=null)throw new IllegalStateException("Дождитесь прибытия резервного курьера");
        advance(t);if(t.incident.type.equals("BREAKDOWN")||t.incident.type.equals("COURIER_UNAVAILABLE"))fleet.disabled(t.courierId,false);
        if("TOMTOM".equals(t.incident.source)){
            Road detour=routing.route(t.position,t.stops.get(t.stopIndex).point,t.incident.point).forTransport(t.transport);
            t.legs.set(t.stopIndex,detour);t.elapsedSeconds=0;
        }
        clearIncident(t);if(t.status.equals("PAUSED"))t.status="RUNNING";t.lastTick=System.currentTimeMillis();save(t);for(Long oid:t.orderIds)event(order(oid),"Происшествие устранено, рейс продолжается");return snapshot(t);
    });}
    public synchronized TripState rescue(Long id,Long replacementId,Auth.Identity user){
        if(!user.admin())Auth.forbidden();final Long[] reserved=new Long[1];
        try{return tx.execute(s->{TripState old=get(id);if(!old.status.equals("PAUSED")||old.incident==null||old.rescueTripId!=null)throw new IllegalStateException("Замена доступна для приостановленного рейса без уже назначенной помощи");
            FleetApi.Driver driver=fleet.get(replacementId);if(!driver.available||driver.disabled||Objects.equals(driver.id,old.courierId))throw new IllegalArgumentException("Выберите другого свободного курьера");
            List<DeliveryOrder> goods=new ArrayList<>();for(Long oid:old.orderIds){DeliveryOrder o=order(oid);if(o.status!=DeliveryOrder.Status.DELIVERED)goods.add(o);}compatible(goods,driver);
            TripState t=new TripState();t.courierId=driver.id;t.courierUserId=driver.userId;t.courierName=driver.name;t.vehicleModel=driver.vehicleModel;t.vehiclePlate=driver.vehiclePlate;t.speed=old.speed;t.transport=driver.transport;t.rescueFromTripId=old.id;t.status="RUNNING";
            t.orderIds=goods.stream().map(o->o.id).toList();t.stops.add(new TripState.Stop("TRANSFER",null,"Передача грузов от остановившегося курьера",old.position));
            for(int i=old.stopIndex;i<old.stops.size();i++)t.stops.add(old.stops.get(i));buildRoads(t,driver.point());insert(t);reserved[0]=t.id;fleet.reserve(driver.id,t.id);
            old.rescueTripId=t.id;old.incident.description="Резервный курьер едет к месту передачи грузов";save(old);save(t);for(Long oid:t.orderIds)event(order(oid),"Назначен резервный курьер. Груз будет передан после его прибытия.");return snapshot(t);
        });}catch(RuntimeException ex){if(reserved[0]!=null)try{fleet.release(replacementId,reserved[0]);}catch(Exception ignored){}throw ex;}
    }
    private void handover(TripState rescue){TripState old=get(rescue.rescueFromTripId);for(Long oid:rescue.orderIds){DeliveryOrder o=order(oid);o.courierId=rescue.courierId;o.tripId=rescue.id;orders.save(o);event(o,"Груз передан резервному курьеру на месте остановки");}old.status="TRANSFERRED";old.needsRelease=true;clearIncident(old);save(old);}
    public synchronized boolean confirm(Long oid,String code,Auth.Identity user){return Boolean.TRUE.equals(tx.execute(s->{
        DeliveryOrder o=order(oid);if(o.tripId==null)throw new IllegalStateException("Груз ещё не назначен в рейс");TripState t=get(o.tripId);authorized(t,user);
        if(!t.status.equals("WAITING_CODE")||!Objects.equals(t.stops.get(t.stopIndex).orderId,oid))throw new IllegalStateException("Сначала прибудьте к получателю");
        long now=System.currentTimeMillis();if(o.codeBlockedUntil>now)return false;
        if(!Objects.equals(o.confirmationCode,code)){o.codeAttempts++;if(o.codeAttempts>=5){o.codeBlockedUntil=now+60000;o.codeAttempts=0;}orders.save(o);return false;}
        o.status=DeliveryOrder.Status.DELIVERED;o.codeAttempts=0;orders.save(o);event(o,"Получатель подтвердил получение одноразовым кодом");t.stops.get(t.stopIndex).done=true;t.stopIndex++;t.elapsedSeconds=0;t.lastTick=now;t.status="RUNNING";if(t.stopIndex==t.stops.size())complete(t);save(t);sync(t);save(t);return true;
    }));}
    public synchronized DeliveryOrder cancel(Long oid,Auth.Identity user){return tx.execute(s->{DeliveryOrder o=order(oid);Auth.owner(user,o.userId);
        if(o.status!=DeliveryOrder.Status.CREATED&&o.status!=DeliveryOrder.Status.ACCEPTED)throw new IllegalStateException("После приёмки груза отмена недоступна");
        if(o.tripId!=null){TripState t=get(o.tripId);if(t.rescueTripId!=null)throw new IllegalStateException("Дождитесь передачи груза резервному курьеру");advance(t);if(t.orderIds.stream().anyMatch(i->order(i).status==DeliveryOrder.Status.IN_TRANSIT))throw new IllegalStateException("В рейсе уже есть принятые грузы. Обратитесь к диспетчеру.");
            t.status="CANCELLED";t.needsRelease=true;for(Long i:t.orderIds){DeliveryOrder other=order(i);other.tripId=null;other.courierId=null;other.status=DeliveryOrder.Status.CREATED;other.price=other.basePrice;other.poolDiscount=0;orders.save(other);event(other,"Рейс расформирован до приёмки грузов");}sync(t);save(t);}
        o=order(oid);o.status=DeliveryOrder.Status.CANCELLED;orders.save(o);event(o,"Отменён отправителем");return o;});}
}
