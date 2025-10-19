package Hibernate_JPA;

import Hibernate_JPA.entities.Reservation;
import Hibernate_JPA.entities.Salle;
import Hibernate_JPA.entities.Utilisateur;
import Hibernate_JPA.services.ReservationService;
import Hibernate_JPA.services.ReservationServiceImpl;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.OptimisticLockException;
import javax.persistence.Persistence;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;

public class ConcurrentReservationSimulator {

    private static final EntityManagerFactory emf =
            Persistence.createEntityManagerFactory("optimistic-locking-demo");
    private static final ReservationService reservationService = new ReservationServiceImpl(emf);

    public static void main(String[] args) throws InterruptedException {
        initData();
        simulateConcurrentReservationConflict();
        emf.close();
    }
    private static void initData() {
        Utilisateur utilisateur1 = new Utilisateur("Dupont", "Jean", "jean.dupont@example.com");
        Utilisateur utilisateur2 = new Utilisateur("Martin", "Sophie", "sophie.martin@example.com");

        Salle salle = new Salle("Salle A101", 30);
        salle.setDescription("Salle de réunion équipée d'un projecteur");

        EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();

            em.persist(utilisateur1);
            em.persist(utilisateur2);
            em.persist(salle);

            Reservation reservation = new Reservation(
                    LocalDateTime.now().plusDays(1).withHour(10).withMinute(0),
                    LocalDateTime.now().plusDays(1).withHour(12).withMinute(0),
                    "Réunion d'équipe"
            );
            reservation.setUtilisateur(utilisateur1);
            reservation.setSalle(salle);

            em.persist(reservation);

            em.getTransaction().commit();
            System.out.println(" Données initialisées avec succès !");
            System.out.println("Réservation créée : " + reservation);
        } catch (Exception e) {
            em.getTransaction().rollback();
            e.printStackTrace();
        } finally {
            em.close(); //  Toujours fermer l’EntityManager
        }
    }

    private static void simulateConcurrentReservationConflict() throws InterruptedException {
        Optional<Reservation> reservationOpt = reservationService.findById(1L);
        if (!reservationOpt.isPresent()) { // ✅ compatible Java 8
            System.out.println("Réservation non trouvée !");
            return;
        }


        System.out.println("Réservation initiale récupérée ");

        CountDownLatch latch = new CountDownLatch(1);

        Thread thread1 = new Thread(() -> {
            try {
                latch.await();
                Reservation r1 = reservationService.findById(1L).get();
                System.out.println("Thread 1 : version = " + r1.getVersion());
                Thread.sleep(1000);
                r1.setMotif("Réunion modifiée par Thread 1");
                reservationService.update(r1);
                System.out.println("Thread 1  : mise à jour réussie");
            } catch (OptimisticLockException e) {
                System.out.println("️ Thread 1 : conflit de verrouillage détecté !");
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        Thread thread2 = new Thread(() -> {
            try {
                latch.await();
                Reservation r2 = reservationService.findById(1L).get();
                System.out.println("Thread 2 : version = " + r2.getVersion());
                r2.setDateDebut(r2.getDateDebut().plusHours(1));
                r2.setDateFin(r2.getDateFin().plusHours(1));
                reservationService.update(r2);
                System.out.println("Thread 2  : mise à jour réussie");
            } catch (OptimisticLockException e) {
                System.out.println("⚠ Thread 2 : conflit de verrouillage détecté !");
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        thread1.start();
        thread2.start();

        latch.countDown();

        thread1.join();
        thread2.join();

        Optional<Reservation> finalRes = reservationService.findById(1L);
        finalRes.ifPresent(r -> {
            System.out.println("\n  État final de la réservation :");
            System.out.println("Motif : " + r.getMotif());
            System.out.println("Début : " + r.getDateDebut());
            System.out.println("Fin : " + r.getDateFin());
            System.out.println("Version : " + r.getVersion());
        });
    }
}
