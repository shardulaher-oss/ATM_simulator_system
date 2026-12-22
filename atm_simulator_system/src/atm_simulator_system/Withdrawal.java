package atm_simulator_system;
import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import java.util.Date;
import java.sql.*;

public class Withdrawal extends JFrame implements ActionListener{
    
    JTextField t1,t2;
    JButton b1,b2,b3;
    JLabel l1,l2,l3,l4;
    String pin;
    Withdrawal(String pin){
        this.pin = pin;
        ImageIcon i1 = new ImageIcon(ClassLoader.getSystemResource("icons/atm.jpg"));
        Image i2 = i1.getImage().getScaledInstance(1000, 1180, Image.SCALE_DEFAULT);
        ImageIcon i3 = new ImageIcon(i2);
        JLabel l3 = new JLabel(i3);
        l3.setBounds(0, 0, 960, 1080);
        add(l3);
        
        l1 = new JLabel("MAXIMUM WITHDRAWAL IS RS.10,000");
        l1.setForeground(Color.WHITE);
        l1.setFont(new Font("System", Font.BOLD, 16));
        
        l2 = new JLabel("PLEASE ENTER YOUR AMOUNT");
        l2.setForeground(Color.WHITE);
        l2.setFont(new Font("System", Font.BOLD, 16));
        
        t1 = new JTextField();
        t1.setFont(new Font("Raleway", Font.BOLD, 25));
        
        b1 = new JButton("WITHDRAW");
        b2 = new JButton("BACK");
        
        setLayout(null);
        
        l1.setBounds(190,350,400,20);
        l3.add(l1);
        
        l2.setBounds(190,400,400,20);
        l3.add(l2);
        
        t1.setBounds(190,450,330,30);
        l3.add(t1);
        
        b1.setBounds(390,588,150,35);
        l3.add(b1);
        
        b2.setBounds(390,633,150,35);
        l3.add(b2);
        
        b1.addActionListener(this);
        b2.addActionListener(this);
        
        setSize(960,1080);
        setLocation(500,0);
        setUndecorated(true);
        setVisible(true);
    }
    
    
    public void actionPerformed(ActionEvent ae){
        try{        
            String amount = t1.getText();
            Date date = new Date();
            if(ae.getSource()==b1){
                int withdrawalAmount;
                try {
                    withdrawalAmount = Integer.parseInt(amount.trim());
                } catch (NumberFormatException e) {
                    JOptionPane.showMessageDialog(null, "Please enter a valid amount");
                    return;
                }
                if(withdrawalAmount <= 0 || withdrawalAmount > 10000){
                    JOptionPane.showMessageDialog(null, "Enter an amount between Rs. 1 and Rs. 10,000");
                    return;
                }else{
                    Conn c1 = new Conn();
                    
                    ResultSet rs = c1.s.executeQuery("select * from bank where pin = '"+pin+"'");
                    int balance = 0;
                    while(rs.next()){
                       if(rs.getString("type").equals("Deposit")){
                           balance += Integer.parseInt(rs.getString("amount"));
                       }else{
                           balance -= Integer.parseInt(rs.getString("amount"));
                       }
                    }
                    if(balance < withdrawalAmount){
                        JOptionPane.showMessageDialog(null, "Insufficient Balance");
                        return;
                    }
                    
                    c1.s.executeUpdate("insert into bank values('"+pin+"', '"+date+"', 'Withdrawl', '"+amount+"')");

                    // The withdrawal is now committed in MySQL. Publish a
                    // withdrawal event to Kafka as a fire-and-forget step: it
                    // runs off the UI thread and never fails the withdrawal if
                    // the broker is slow or unavailable.
                    publishWithdrawalEvent(c1, withdrawalAmount);

                    JOptionPane.showMessageDialog(null, "Rs. "+amount+" Debited Successfully");

                    setVisible(false);
                    new Transactions(pin).setVisible(true);
                }
            }else if(ae.getSource()==b2){
                setVisible(false);
                new Transactions(pin).setVisible(true);
            }
        }catch(Exception e){
                e.printStackTrace();
                System.out.println("error: "+e);
        }

    }

    /**
     * Builds a {@link WithdrawalEvent} for the just-committed withdrawal and
     * hands it to the Kafka producer. Wrapped in a Throwable-catch so that a
     * missing Kafka library or an unreachable broker can never roll back or
     * block the withdrawal the customer already completed.
     *
     * @param conn             the open DB connection (reused to look up the card)
     * @param withdrawalAmount the amount already debited, in rupees
     */
    private void publishWithdrawalEvent(Conn conn, long withdrawalAmount) {
        try {
            WithdrawalEvent event = new WithdrawalEvent(
                    java.util.UUID.randomUUID().toString(),
                    maskedAccountReference(conn),
                    WithdrawalEvent.TYPE_WITHDRAWAL,
                    withdrawalAmount,
                    java.time.Instant.now().toString(),
                    WithdrawalEvent.STATUS_SUCCESS);
            KafkaProducerService.getInstance().publishWithdrawal(event);
        } catch (Throwable t) {
            // Includes NoClassDefFoundError when the Kafka JARs are absent.
            System.err.println("Could not publish withdrawal event: " + t);
        }
    }

    /**
     * Looks up the card number for the current PIN and returns a masked form, so
     * the event and the audit trail carry a usable account reference without
     * ever exposing the raw PIN or the full card number.
     */
    private String maskedAccountReference(Conn conn) {
        try {
            ResultSet rs = conn.s.executeQuery(
                    "select cardnumber from login where pinnumber = '"+pin+"'");
            if (rs.next()) {
                String card = rs.getString("cardnumber");
                if (card != null && card.length() >= 4) {
                    return "XXXXXXXXXXXX" + card.substring(card.length() - 4);
                }
            }
        } catch (Exception ignored) {
            // fall through to the safe default
        }
        return "UNKNOWN";
    }

    public static void main(String[] args){
        new Withdrawal("").setVisible(true);
    }
}
